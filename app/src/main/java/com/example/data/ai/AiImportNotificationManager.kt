package com.example.data.ai

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object AiImportNotificationManager {

    const val EXTRA_OPEN_AI_SUBJECT_ID = "com.example.studyvault.EXTRA_OPEN_AI_SUBJECT_ID"
    const val EXTRA_OPEN_AI_JOB_ID = "com.example.studyvault.EXTRA_OPEN_AI_JOB_ID"

    const val CHANNEL_READY_ID = "studyvault_ai_import_ready"
    private const val NOTIFICATION_READY_ID_BASE = 43000

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureReadyChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_READY_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_READY_ID,
                "AI Import Ready",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifies when an AI import job finishes with questions ready to review."
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun buildOpenJobReviewIntent(
        context: Context,
        subjectId: Long,
        jobId: Long
    ): Intent {
        return Intent(context, MainActivity::class.java).apply {
            action = "com.example.studyvault.OPEN_AI_JOB_REVIEW_$jobId"
            putExtra(EXTRA_OPEN_AI_SUBJECT_ID, subjectId)
            putExtra(EXTRA_OPEN_AI_JOB_ID, jobId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
    }

    fun buildOpenJobReviewPendingIntent(
        context: Context,
        subjectId: Long,
        jobId: Long
    ): PendingIntent {
        val intent = buildOpenJobReviewIntent(context, subjectId, jobId)
        val requestCode = (NOTIFICATION_READY_ID_BASE + (jobId % 10000L).toInt())
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildJobReadyMessage(promptText: String, pendingCount: Int): String {
        val label = if (pendingCount == 1) "1 result ready to review" else "$pendingCount results ready to review"
        return "${promptText.trim()}: $label"
    }

    @SuppressLint("MissingPermission")
    fun postJobReadyNotification(
        context: Context,
        subjectId: Long,
        jobId: Long,
        promptText: String,
        pendingCount: Int
    ) {
        if (pendingCount <= 0) return
        ensureReadyChannel(context)
        if (!hasNotificationPermission(context)) return

        val message = buildJobReadyMessage(promptText, pendingCount)
        val openPending = buildOpenJobReviewPendingIntent(context, subjectId, jobId)
        val notification = NotificationCompat.Builder(context, CHANNEL_READY_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(message)
            .setContentText("Tap to review questions in StudyVault")
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()

        runCatching {
            val nm = NotificationManagerCompat.from(context)
            nm.notify(NOTIFICATION_READY_ID_BASE + (jobId % 10000L).toInt(), notification)
        }
    }
}
