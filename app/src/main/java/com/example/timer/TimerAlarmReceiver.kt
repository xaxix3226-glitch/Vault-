package com.example.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.util.QuestionTimerStatus
import com.example.data.util.TimerSettings

/**
 * Fires reliably from AlarmManager when a running question timer reaches zero in the
 * background or while the phone screen is locked.
 */
class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val current = TimerSettings.getPersistedTimer(context)
        val intentQuestionId = intent.getLongExtra(ExamTimerNotificationManager.EXTRA_QUESTION_ID, -1L)
        val questionId = if (intentQuestionId > 0L) intentQuestionId else current.questionId
        val label = intent.getStringExtra(ExamTimerNotificationManager.EXTRA_QUESTION_LABEL)
            ?.ifBlank { null }
            ?: TimerSettings.getTimerQuestionLabel(context)

        if (current.status == QuestionTimerStatus.RUNNING &&
            (current.questionId <= 0L || current.questionId == questionId)
        ) {
            TimerSettings.savePersistedTimer(
                context,
                current.copy(
                    status = QuestionTimerStatus.FINISHED,
                    pausedRemainingMs = 0L,
                    completionAlerted = true
                )
            )
        }

        runCatching {
            context.stopService(Intent(context, ExamTimerService::class.java))
        }
        ExamTimerNotificationManager.postTimeUpNotification(
            context = context,
            questionId = questionId,
            questionLabel = label
        )
    }
}
