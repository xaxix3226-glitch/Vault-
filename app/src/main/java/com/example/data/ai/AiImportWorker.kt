package com.example.data.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.data.DataModule

class AiImportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val CHANNEL_ID = "studyvault_ai_import"
        const val NOTIFICATION_ID = 4102
        const val KEY_CURRENT = "current_paper"
        const val KEY_TOTAL = "total_papers"
        const val KEY_LOCAL_READ_ONLY = "local_read_only"
        const val KEY_OFFLINE_NUMBER_JOBS_ONLY = "offline_number_jobs_only"
        const val KEY_RESUME_EXPIRED_DAILY = "resume_expired_daily"
        const val KEY_SAVE_FULL_PAPERS_ONLY = "save_full_papers_only"
    }

    override suspend fun doWork(): Result {
        ensureNotificationChannel()
        val repo = DataModule.provideAiImportRepository(applicationContext)

        if (inputData.getBoolean(KEY_SAVE_FULL_PAPERS_ONLY, false)) {
            repo.savePendingFullPapersAcrossJobs()
            return Result.success()
        }

        if (inputData.getBoolean(KEY_LOCAL_READ_ONLY, false)) {
            repo.processLocalReadingForPausedJobs()
            return Result.success()
        }

        val offlineNumberJobsOnly = inputData.getBoolean(KEY_OFFLINE_NUMBER_JOBS_ONLY, false)

        if (!offlineNumberJobsOnly && inputData.getBoolean(KEY_RESUME_EXPIRED_DAILY, false)) {
            repo.resumeExpiredDailyLimitJobs()
        }

        runCatching {
            setForeground(createForegroundInfo(current = 0, total = 0, label = "AI import"))
        }

        while (true) {
            val outcome = repo.processNextPendingJobs(
                offlineNumberJobsOnly = offlineNumberJobsOnly,
                onReadProgress = { current, total, _ ->
                    runCatching { setProgress(workDataOf(KEY_CURRENT to current, KEY_TOTAL to total)) }
                    val label = if (total > 0 && current > 0) {
                        "AI import: paper $current of $total"
                    } else {
                        "Reading on your phone"
                    }
                    runCatching {
                        setForeground(
                            createForegroundInfo(
                                current = current,
                                total = total,
                                label = label
                            )
                        )
                    }
                },
                onProgress = { current, total, _ ->
                    runCatching { setProgress(workDataOf(KEY_CURRENT to current, KEY_TOTAL to total)) }
                    val label = if (total > 0 && current > 0) {
                        "AI import: paper $current of $total"
                    } else {
                        "AI import"
                    }
                    runCatching {
                        setForeground(
                            createForegroundInfo(
                                current = current,
                                total = total,
                                label = label
                            )
                        )
                    }
                }
            )

            when (outcome) {
                JobQueueExecutionOutcome.Done -> {
                    val hasMore = if (offlineNumberJobsOnly) {
                        repo.hasRunnableNumberOnlyJobsSync()
                    } else {
                        repo.hasRunnableJobsSync()
                    }
                    if (hasMore) {
                        continue
                    }
                    return Result.success()
                }
                JobQueueExecutionOutcome.RetryWhenNetworkAvailable -> {
                    AiImportQueueManager.enqueueProcessing(applicationContext)
                    return Result.success()
                }
                is JobQueueExecutionOutcome.DailyQuotaPaused -> {
                    AiImportQueueManager.scheduleDailyQuotaResume(
                        context = applicationContext,
                        resumeAtEpochMs = outcome.resumeAtEpochMs
                    )
                    return Result.success()
                }
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureNotificationChannel()
        return createForegroundInfo(current = 0, total = 0, label = "AI import")
    }

    private fun createForegroundInfo(
        current: Int,
        total: Int,
        label: String
    ): ForegroundInfo {
        val title = label.ifBlank {
            if (total > 0 && current > 0) {
                "AI import: paper $current of $total"
            } else {
                "AI import"
            }
        }

        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText("Import with AI")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (total > 0) {
            builder.setProgress(total, current.coerceIn(0, total), false)
        } else {
            builder.setProgress(0, 0, true)
        }

        val notification = builder.build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "AI Paper Import",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows progress while reading papers and finding questions"
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }
}
