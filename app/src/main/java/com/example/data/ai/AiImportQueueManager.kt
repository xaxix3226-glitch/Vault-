package com.example.data.ai

import android.content.Context
import android.os.Looper
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Schedules and re-arms the single global persistent WorkManager queue (`studyvault_ai_import_queue`)
 * across all subjects, respecting Wi-Fi only preference, automatic daily quota resume, and
 * offline on-device reading.
 */
object AiImportQueueManager {

    const val UNIQUE_WORK_NAME = "studyvault_ai_import_queue"
    const val UNIQUE_DAILY_RESUME_WORK_NAME = "studyvault_ai_daily_resume"
    const val UNIQUE_LOCAL_READ_WORK_NAME = "studyvault_ai_local_read"
    const val UNIQUE_SAVE_FULL_PAPERS_WORK_NAME = "studyvault_ai_save_full_papers"

    fun enqueueProcessing(context: Context, replaceExisting: Boolean = false) {
        val appContext = context.applicationContext
        val wifiOnly = AiKeyStoreManager.isWifiOnly(appContext)
        val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .build()

        val request = OneTimeWorkRequestBuilder<AiImportWorker>()
            .setConstraints(constraints)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()

        val wm = WorkManager.getInstance(appContext)
        val policy = if (replaceExisting) {
            ExistingWorkPolicy.REPLACE
        } else if (Looper.myLooper() != Looper.getMainLooper()) {
            val infos = runCatching { wm.getWorkInfosForUniqueWork(UNIQUE_WORK_NAME).get() }.getOrNull().orEmpty()
            val hasRunning = infos.any { it.state == WorkInfo.State.RUNNING }
            val hasEnqueued = infos.any { it.state == WorkInfo.State.ENQUEUED }
            if (hasRunning && !hasEnqueued) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP
        } else {
            ExistingWorkPolicy.KEEP
        }

        wm.enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            policy,
            request
        )
    }

    fun enqueueImmediateTryNow(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_DAILY_RESUME_WORK_NAME)
        }
        enqueueProcessing(appContext, replaceExisting = true)
    }

    fun scheduleDailyQuotaResume(context: Context, resumeAtEpochMs: Long) {
        val appContext = context.applicationContext
        val delayMs = (resumeAtEpochMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
        val wifiOnly = AiKeyStoreManager.isWifiOnly(appContext)
        val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED

        val request = OneTimeWorkRequestBuilder<AiImportWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(AiImportWorker.KEY_RESUME_EXPIRED_DAILY to true))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(networkType).build())
            .build()

        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIQUE_DAILY_RESUME_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun enqueueLocalReadOnly(context: Context) {
        val appContext = context.applicationContext
        val request = OneTimeWorkRequestBuilder<AiImportWorker>()
            .setInputData(workDataOf(AiImportWorker.KEY_LOCAL_READ_ONLY to true))
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIQUE_LOCAL_READ_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun enqueueSaveFullPapersOnly(context: Context) {
        val appContext = context.applicationContext
        val request = OneTimeWorkRequestBuilder<AiImportWorker>()
            .setInputData(workDataOf(AiImportWorker.KEY_SAVE_FULL_PAPERS_ONLY to true))
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIQUE_SAVE_FULL_PAPERS_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    fun rescheduleForNetworkPreferenceChange(context: Context) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            val runnable = runCatching {
                AppDatabase.getInstance(appContext).aiImportDao().getRunnableJobsSync()
            }.getOrDefault(emptyList())
            if (runnable.isNotEmpty()) {
                enqueueProcessing(appContext, replaceExisting = true)
            }
            val daily = runCatching {
                AppDatabase.getInstance(appContext).aiImportDao().getDailyPausedJobsSync()
            }.getOrDefault(emptyList())
            val earliestResume = daily.mapNotNull { it.pausedUntilEpochMs }.minOrNull()
            if (earliestResume != null) {
                scheduleDailyQuotaResume(appContext, earliestResume)
            }
        }
    }

    fun ensureEnqueuedIfPending(context: Context) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            val dao = AppDatabase.getInstance(appContext).aiImportDao()
            val now = System.currentTimeMillis()

            val dailyPaused = runCatching { dao.getDailyPausedJobsSync() }.getOrDefault(emptyList())
            val expired = dailyPaused.filter { it.pausedUntilEpochMs == null || it.pausedUntilEpochMs <= now }
            expired.forEach { job ->
                dao.updateJobStatusFull(
                    jobId = job.id,
                    status = com.example.data.local.entity.AiImportJobEntity.STATUS_QUEUED,
                    statusMessage = com.example.data.local.entity.AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
                    pausedUntilEpochMs = null
                )
            }

            val stillDaily = dailyPaused.filter { it.pausedUntilEpochMs != null && it.pausedUntilEpochMs > now }
            val nextResume = stillDaily.mapNotNull { it.pausedUntilEpochMs }.minOrNull()
            if (nextResume != null) {
                scheduleDailyQuotaResume(appContext, nextResume)
            }
            if (stillDaily.isNotEmpty()) {
                enqueueLocalReadOnly(appContext)
            }

            val runnable = runCatching { dao.getRunnableJobsSync() }.getOrDefault(emptyList())
            if (runnable.isNotEmpty()) {
                enqueueProcessing(appContext)
            }
        }
    }
}
