package com.example.data.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.example.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CrashReportInfo(
    val timestampMs: Long,
    val exceptionSummary: String,
    val lastScreenSummary: String,
    val reportText: String,
    val file: File
)

object CrashRecoveryManager {

    private const val TAG = "CrashRecoveryManager"
    const val SUPPORT_EMAIL = "spja095@gmail.com"
    private const val SAFETY_DIR_NAME = "safety"
    private const val REPORT_FILE_NAME = "last_crash_report.txt"
    private const val SUMMARY_PREFS = "studyvault_runtime_state"
    private const val KEY_LAST_SCREEN = "last_screen_summary"

    @Volatile
    private var currentScreenSummary: String = "Home"

    @Volatile
    private var isInstalled = false

    fun setCurrentScreenSummary(context: Context, summary: String) {
        val safeSummary = summary.take(80)
        currentScreenSummary = safeSummary
        runCatching {
            context.applicationContext
                .getSharedPreferences(SUMMARY_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_SCREEN, safeSummary)
                .apply()
        }
    }

    fun getReportFile(context: Context): File {
        val safetyDir = File(context.filesDir, SAFETY_DIR_NAME)
        if (!safetyDir.exists()) safetyDir.mkdirs()
        return File(safetyDir, REPORT_FILE_NAME)
    }

    fun installGlobalHandler(context: Context) {
        if (isInstalled) return
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrashReportSynchronously(appContext, thread, throwable)
            } catch (e: Throwable) {
                Log.e(TAG, "Failed writing crash report", e)
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
        isInstalled = true
    }

    fun writeCrashReportSynchronously(
        context: Context,
        thread: Thread,
        throwable: Throwable,
        timestampMs: Long = System.currentTimeMillis()
    ): File {
        val reportFile = getReportFile(context)
        val profile = runCatching { DeviceCapabilityUtils.getProfile(context) }.getOrNull()
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val stackLines = sw.toString().lines().take(24).joinToString("\n")

        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date(timestampMs))
        val excSummary = "${throwable.javaClass.simpleName}: ${throwable.message ?: "Unexpected error"}".take(160)
        val persistedScreen = runCatching {
            context.applicationContext
                .getSharedPreferences(SUMMARY_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_LAST_SCREEN, currentScreenSummary)
        }.getOrNull() ?: currentScreenSummary

        val body = buildString {
            appendLine("timestampMs=$timestampMs")
            appendLine("time=$dateStr")
            appendLine("appVersion=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("androidSdk=${Build.VERSION.SDK_INT}")
            appendLine("device=${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("lowRamMode=${profile?.lowRamMode ?: false} memoryClassMb=${profile?.memoryClassMb ?: 0}")
            appendLine("thread=${thread.name}")
            appendLine("lastScreen=$persistedScreen")
            appendLine("summary=$excSummary")
            appendLine("--- STACK TRACE ---")
            appendLine(stackLines)
        }

        reportFile.writeText(body)
        return reportFile
    }

    fun getPendingCrashReport(context: Context): CrashReportInfo? {
        val file = getReportFile(context)
        if (!file.exists() || file.length() <= 0L) return null
        return try {
            val content = file.readText()
            val lines = content.lines()
            val ts = lines.firstOrNull { it.startsWith("timestampMs=") }
                ?.substringAfter("timestampMs=")
                ?.toLongOrNull() ?: file.lastModified()
            val summary = lines.firstOrNull { it.startsWith("summary=") }
                ?.substringAfter("summary=")
                ?: "Unexpected application error"
            val screen = lines.firstOrNull { it.startsWith("lastScreen=") }
                ?.substringAfter("lastScreen=")
                ?: "Unknown"
            CrashReportInfo(
                timestampMs = ts,
                exceptionSummary = summary,
                lastScreenSummary = screen,
                reportText = content,
                file = file
            )
        } catch (e: Exception) {
            null
        }
    }

    fun dismissPendingCrashReport(context: Context) {
        runCatching {
            val file = getReportFile(context)
            if (file.exists()) {
                file.delete()
            }
        }
    }

    fun buildCrashReportEmailIntent(context: Context, info: CrashReportInfo): Intent {
        val subject = "StudyVault Crash Report v${BuildConfig.VERSION_NAME}"
        val body = buildString {
            appendLine("Hi StudyVault developer,")
            appendLine()
            appendLine("The app closed unexpectedly. Here is the short diagnostic log:")
            appendLine()
            appendLine(info.reportText.take(3500))
        }
        return buildEmailDraftIntent(
            context = context,
            recipient = SUPPORT_EMAIL,
            subject = subject,
            body = body,
            attachmentFile = info.file
        )
    }

    fun buildFeedbackEmailIntent(context: Context): Intent {
        val profile = runCatching { DeviceCapabilityUtils.getProfile(context) }.getOrNull()
        val subject = "StudyVault Feedback v${BuildConfig.VERSION_NAME}"
        val body = buildString {
            appendLine("App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android SDK: ${Build.VERSION.SDK_INT}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            if (profile != null) {
                appendLine("RAM class: ${profile.memoryClassMb} MB (Low-RAM mode: ${profile.lowRamMode})")
            }
            appendLine()
            appendLine("Feedback:")
            appendLine()
        }
        return buildEmailDraftIntent(
            context = context,
            recipient = SUPPORT_EMAIL,
            subject = subject,
            body = body,
            attachmentFile = null
        )
    }

    fun buildEmailDraftIntent(
        context: Context,
        recipient: String = SUPPORT_EMAIL,
        subject: String,
        body: String,
        attachmentFile: File? = null
    ): Intent {
        return if (attachmentFile != null && attachmentFile.exists()) {
            val uri: Uri? = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.provider", attachmentFile)
            }.getOrNull()
            Intent(Intent.ACTION_SEND).apply {
                type = "message/rfc822"
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                if (uri != null) {
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("Crash Report", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        } else {
            Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:$recipient")
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
        }
    }
}
