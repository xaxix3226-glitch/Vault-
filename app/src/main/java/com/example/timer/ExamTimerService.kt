package com.example.timer

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.example.data.util.QuestionTimerStatus
import com.example.data.util.TimerSettings

/**
 * Lightweight foreground service keeping an ongoing countdown/overtime notification visible
 * while the user switches apps or locks the screen during an active question timer.
 */
class ExamTimerService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val persisted = TimerSettings.getPersistedTimer(this)
        val questionId = intent?.getLongExtra(
            ExamTimerNotificationManager.EXTRA_QUESTION_ID,
            persisted.questionId
        )?.takeIf { it > 0L } ?: persisted.questionId
        val label = intent?.getStringExtra(ExamTimerNotificationManager.EXTRA_QUESTION_LABEL)
            ?.ifBlank { null }
            ?: TimerSettings.getTimerQuestionLabel(this)

        val shouldStayActive = persisted.status == QuestionTimerStatus.RUNNING ||
            persisted.status == QuestionTimerStatus.PAUSED ||
            persisted.status == QuestionTimerStatus.OVERTIME

        if (!shouldStayActive || questionId <= 0L) {
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = ExamTimerNotificationManager.buildOngoingNotification(
            context = this,
            questionId = questionId,
            questionLabel = label,
            state = persisted
        )

        val fgsStarted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    ExamTimerNotificationManager.NOTIFICATION_ONGOING_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(
                    ExamTimerNotificationManager.NOTIFICATION_ONGOING_ID,
                    notification
                )
            }
            true
        }.getOrDefault(false)

        if (!fgsStarted) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun stopForegroundCompat() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
    }

    companion object {
        const val ACTION_SYNC = "com.example.studyvault.ACTION_SYNC_EXAM_TIMER"
    }
}
