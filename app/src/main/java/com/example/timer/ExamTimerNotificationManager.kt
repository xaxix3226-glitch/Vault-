package com.example.timer

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.util.PersistedQuestionTimer
import com.example.data.util.QuestionTimerStatus
import com.example.data.util.TimerSettings

object ExamTimerNotificationManager {

    const val EXTRA_OPEN_QUESTION_ID = "com.example.studyvault.EXTRA_OPEN_QUESTION_ID"
    const val EXTRA_QUESTION_ID = "com.example.studyvault.EXTRA_QUESTION_ID"
    const val EXTRA_QUESTION_LABEL = "com.example.studyvault.EXTRA_QUESTION_LABEL"

    const val CHANNEL_ONGOING_ID = "exam_timer_ongoing"
    const val CHANNEL_ALERT_ID = "exam_timer_alerts"

    const val NOTIFICATION_ONGOING_ID = 4201
    const val NOTIFICATION_ALERT_ID = 4202
    private const val ALARM_REQUEST_CODE = 4210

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

    fun formatLabel(rawLabel: String?): String {
        return rawLabel?.trim()?.ifBlank { null } ?: "Question"
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        if (manager.getNotificationChannel(CHANNEL_ONGOING_ID) == null) {
            val ongoingChannel = NotificationChannel(
                CHANNEL_ONGOING_ID,
                "Running Exam Timer",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows remaining time while an exam question timer is running."
                setSound(null, null)
                enableVibration(false)
            }
            manager.createNotificationChannel(ongoingChannel)
        }

        if (manager.getNotificationChannel(CHANNEL_ALERT_ID) == null) {
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val alertChannel = NotificationChannel(
                CHANNEL_ALERT_ID,
                "Timer Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifies when your exam question timer finishes."
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 350L, 200L, 350L)
                if (soundUri != null) {
                    setSound(soundUri, audioAttrs)
                }
            }
            manager.createNotificationChannel(alertChannel)
        }
    }

    fun buildOpenQuestionIntent(context: Context, questionId: Long): Intent {
        return Intent(context, MainActivity::class.java).apply {
            action = "com.example.studyvault.OPEN_TIMER_QUESTION_$questionId"
            putExtra(EXTRA_OPEN_QUESTION_ID, questionId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
    }

    fun buildOpenQuestionPendingIntent(
        context: Context,
        questionId: Long,
        requestCode: Int
    ): PendingIntent {
        val intent = buildOpenQuestionIntent(context, questionId)
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildOngoingNotification(
        context: Context,
        questionId: Long,
        questionLabel: String?,
        state: PersistedQuestionTimer
    ): Notification {
        ensureChannels(context)
        val label = formatLabel(questionLabel)
        val openPending = buildOpenQuestionPendingIntent(context, questionId, 1001)
        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Timer: $label")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)

        when (state.status) {
            QuestionTimerStatus.RUNNING -> {
                builder
                    .setContentText("Counting down (${state.marks} marks)")
                    .setWhen(state.endEpochMs)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
            }
            QuestionTimerStatus.OVERTIME -> {
                builder
                    .setContentText("Overtime running • Tap to open")
                    .setWhen(state.endEpochMs)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(false)
            }
            QuestionTimerStatus.PAUSED -> {
                val statusText = if (state.isOvertime) {
                    "Paused in overtime (+${TimerSettings.formatOvertimeMs(-state.pausedRemainingMs)})"
                } else {
                    "Paused • ${TimerSettings.formatCountdownMs(state.pausedRemainingMs)} left"
                }
                builder
                    .setContentText(statusText)
                    .setUsesChronometer(false)
                    .setShowWhen(false)
            }
            else -> {
                builder.setContentText("Timer active")
            }
        }
        return builder.build()
    }

    @SuppressLint("MissingPermission")
    fun postTimeUpNotification(
        context: Context,
        questionId: Long,
        questionLabel: String?
    ) {
        ensureChannels(context)
        val prefs = TimerSettings.getPreferences(context)
        if (prefs.vibrationEnabled) {
            triggerAlertVibration(context)
        }
        if (prefs.soundEnabled) {
            triggerAlertSound(context)
        }
        if (!hasNotificationPermission(context)) return

        val label = formatLabel(questionLabel)
        val openPending = buildOpenQuestionPendingIntent(context, questionId, 1002)
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

        val builder = NotificationCompat.Builder(context, CHANNEL_ALERT_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Time's up: $label")
            .setContentText("Tap to reopen this question")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openPending)

        if (prefs.soundEnabled && soundUri != null) {
            builder.setSound(soundUri)
        } else {
            builder.setSilent(true)
        }
        if (prefs.vibrationEnabled) {
            builder.setVibrate(longArrayOf(0L, 350L, 200L, 350L))
        }

        runCatching {
            val nm = NotificationManagerCompat.from(context)
            nm.cancel(NOTIFICATION_ONGOING_ID)
            nm.notify(NOTIFICATION_ALERT_ID, builder.build())
        }
    }

    fun scheduleAlarm(
        context: Context,
        questionId: Long,
        questionLabel: String?,
        triggerAtEpochMs: Long
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val label = formatLabel(questionLabel)
        val receiverIntent = Intent(context, TimerAlarmReceiver::class.java).apply {
            putExtra(EXTRA_QUESTION_ID, questionId)
            putExtra(EXTRA_QUESTION_LABEL, label)
        }
        val alarmPending = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            receiverIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val showPending = buildOpenQuestionPendingIntent(context, questionId, 1003)

        runCatching {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                val info = AlarmManager.AlarmClockInfo(triggerAtEpochMs, showPending)
                alarmManager.setAlarmClock(info, alarmPending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtEpochMs, alarmPending)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtEpochMs, alarmPending)
            }
        }
    }

    fun cancelAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val receiverIntent = Intent(context, TimerAlarmReceiver::class.java)
        val alarmPending = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            receiverIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        runCatching { alarmManager.cancel(alarmPending) }
        runCatching { alarmPending.cancel() }
    }

    @SuppressLint("MissingPermission")
    fun syncServiceAndAlarm(
        context: Context,
        state: PersistedQuestionTimer,
        questionLabel: String?
    ) {
        val appContext = context.applicationContext
        val cleanLabel = formatLabel(questionLabel)
        TimerSettings.setTimerQuestionLabel(appContext, cleanLabel)
        ensureChannels(appContext)

        when (state.status) {
            QuestionTimerStatus.RUNNING -> {
                scheduleAlarm(appContext, state.questionId, cleanLabel, state.endEpochMs)
                startOrUpdateService(appContext, state, cleanLabel)
            }
            QuestionTimerStatus.OVERTIME,
            QuestionTimerStatus.PAUSED -> {
                cancelAlarm(appContext)
                startOrUpdateService(appContext, state, cleanLabel)
            }
            QuestionTimerStatus.FINISHED -> {
                cancelAlarm(appContext)
                stopService(appContext)
            }
            QuestionTimerStatus.IDLE -> {
                cancelAlarm(appContext)
                stopService(appContext)
                runCatching {
                    val nm = NotificationManagerCompat.from(appContext)
                    nm.cancel(NOTIFICATION_ONGOING_ID)
                    nm.cancel(NOTIFICATION_ALERT_ID)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startOrUpdateService(
        context: Context,
        state: PersistedQuestionTimer,
        questionLabel: String
    ) {
        val serviceIntent = Intent(context, ExamTimerService::class.java).apply {
            action = ExamTimerService.ACTION_SYNC
            putExtra(EXTRA_QUESTION_ID, state.questionId)
            putExtra(EXTRA_QUESTION_LABEL, questionLabel)
        }
        val started = runCatching {
            ContextCompat.startForegroundService(context, serviceIntent)
            true
        }.getOrDefault(false)

        if (!started && hasNotificationPermission(context)) {
            runCatching {
                val notification = buildOngoingNotification(
                    context = context,
                    questionId = state.questionId,
                    questionLabel = questionLabel,
                    state = state
                )
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ONGOING_ID, notification)
            }
        }
    }

    private fun stopService(context: Context) {
        runCatching {
            context.stopService(Intent(context, ExamTimerService::class.java))
        }
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ONGOING_ID)
        }
    }

    private fun triggerAlertVibration(context: Context) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(500L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(
                        VibrationEffect.createOneShot(500L, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(500L)
                }
            }
        }
    }

    private fun triggerAlertSound(context: Context) {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            if (uri != null) {
                RingtoneManager.getRingtone(context, uri)?.play()
            }
        }
    }
}
