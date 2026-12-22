package com.example.data.util

import android.content.Context
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

enum class QuestionTimerStatus {
    IDLE,
    RUNNING,
    PAUSED,
    FINISHED,
    OVERTIME
}

enum class DoneMarkerDuration(
    val label: String,
    val durationMs: Long?
) {
    ONE_WEEK("1 week", 7L * 24L * 60L * 60L * 1000L),
    ONE_MONTH("1 month", 30L * 24L * 60L * 60L * 1000L),
    THREE_MONTHS("3 months", 90L * 24L * 60L * 60L * 1000L),
    FOREVER("Forever", null);

    fun cutoffTimestampMs(nowMs: Long = System.currentTimeMillis()): Long? =
        durationMs?.let { nowMs - it }
}

data class TimerPreferences(
    val minutesPerMarkTenths: Int = TimerSettings.DEFAULT_MINUTES_PER_MARK_TENTHS,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val showTimerOnQuestions: Boolean = true,
    val lastSuggestedMarks: Int? = null,
    val pillOnRightEdge: Boolean = true,
    val pillYFraction: Float = 0.5f,
    val doneMarkerDuration: DoneMarkerDuration = DoneMarkerDuration.ONE_MONTH
) {
    val minutesPerMark: Float
        get() = minutesPerMarkTenths / 10f

    fun formattedMinutesPerMark(): String =
        String.format(Locale.US, "%.1f", minutesPerMarkTenths / 10.0)
}

data class PersistedQuestionTimer(
    val questionId: Long = -1L,
    val marks: Int = TimerSettings.DEFAULT_PICKER_MARKS,
    val totalDurationMs: Long = 0L,
    val endEpochMs: Long = 0L,
    val pausedRemainingMs: Long = 0L,
    val status: QuestionTimerStatus = QuestionTimerStatus.IDLE,
    val completionAlerted: Boolean = false,
    val isOvertime: Boolean = false
)

data class TimerCompletionSummary(
    val questionId: Long,
    val elapsedSeconds: Int,
    val targetSeconds: Int,
    val deltaSeconds: Int,
    val isOvertime: Boolean,
    val marks: Int
)

enum class TimerColorBand {
    TEAL,
    AMBER,
    RED
}

/**
 * Manages timer settings, floating pill dock position, last suggested marks,
 * question viewer scroll position memory, and wall-clock-backed countdown/overtime state.
 */
object TimerSettings {
    private const val PREFS_NAME = "studyvault_prefs"

    const val MIN_MARKS = 1
    const val MAX_MARKS = 150
    const val DEFAULT_PICKER_MARKS = 10

    const val MIN_MINUTES_PER_MARK_TENTHS = 5   // 0.5 min/mark
    const val MAX_MINUTES_PER_MARK_TENTHS = 30  // 3.0 min/mark
    const val DEFAULT_MINUTES_PER_MARK_TENTHS = 12 // 1.2 min/mark

    private const val KEY_MIN_PER_MARK_TENTHS = "timer_minutes_per_mark_tenths"
    private const val KEY_SOUND_ENABLED = "timer_sound_enabled"
    private const val KEY_VIBRATION_ENABLED = "timer_vibration_enabled"
    private const val KEY_SHOW_ON_QUESTIONS = "timer_show_on_questions"
    private const val KEY_LAST_SUGGESTED_MARKS = "timer_last_suggested_marks"
    private const val KEY_PILL_RIGHT_EDGE = "timer_pill_right_edge"
    private const val KEY_PILL_Y_FRACTION = "timer_pill_y_fraction"

    private const val KEY_TIMER_QUESTION_ID = "active_timer_question_id"
    private const val KEY_TIMER_MARKS = "active_timer_marks"
    private const val KEY_TIMER_TOTAL_MS = "active_timer_total_ms"
    private const val KEY_TIMER_END_EPOCH_MS = "active_timer_end_epoch_ms"
    private const val KEY_TIMER_PAUSED_REMAINING_MS = "active_timer_paused_remaining_ms"
    private const val KEY_TIMER_STATUS = "active_timer_status"
    private const val KEY_TIMER_ALERTED = "active_timer_alerted"
    private const val KEY_TIMER_IS_OVERTIME = "active_timer_is_overtime"

    private const val KEY_SCROLL_Y_PREFIX = "question_scroll_y_"
    private const val KEY_WELCOME_COMPLETED = "welcome_onboarding_completed"
    private const val KEY_LAST_OPENED_QUESTION_ID = "last_opened_question_id"
    private const val KEY_TIMER_QUESTION_LABEL = "active_timer_question_label"
    private const val KEY_NOTIF_PERMISSION_REQUESTED = "timer_notif_permission_requested"
    private const val KEY_DONE_MARKER_DURATION = "practice_done_marker_duration"

    fun hasRequestedNotificationPermission(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NOTIF_PERMISSION_REQUESTED, false)
    }

    fun setNotificationPermissionRequested(context: Context, requested: Boolean = true) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NOTIF_PERMISSION_REQUESTED, requested)
            .apply()
    }

    fun getTimerQuestionLabel(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TIMER_QUESTION_LABEL, "")
            .orEmpty()
    }

    fun setTimerQuestionLabel(context: Context, label: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TIMER_QUESTION_LABEL, label)
            .apply()
    }

    fun getPreferences(context: Context): TimerPreferences {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val tenths = prefs.getInt(KEY_MIN_PER_MARK_TENTHS, DEFAULT_MINUTES_PER_MARK_TENTHS)
            .coerceIn(MIN_MINUTES_PER_MARK_TENTHS, MAX_MINUTES_PER_MARK_TENTHS)
        val suggested = prefs.getInt(KEY_LAST_SUGGESTED_MARKS, -1)
            .takeIf { it in MIN_MARKS..MAX_MARKS }
        val rawDoneDur = prefs.getString(KEY_DONE_MARKER_DURATION, DoneMarkerDuration.ONE_MONTH.name)
        val doneDur = runCatching {
            DoneMarkerDuration.valueOf(rawDoneDur ?: DoneMarkerDuration.ONE_MONTH.name)
        }.getOrDefault(DoneMarkerDuration.ONE_MONTH)
        return TimerPreferences(
            minutesPerMarkTenths = tenths,
            soundEnabled = prefs.getBoolean(KEY_SOUND_ENABLED, true),
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION_ENABLED, true),
            showTimerOnQuestions = prefs.getBoolean(KEY_SHOW_ON_QUESTIONS, true),
            lastSuggestedMarks = suggested,
            pillOnRightEdge = prefs.getBoolean(KEY_PILL_RIGHT_EDGE, true),
            pillYFraction = prefs.getFloat(KEY_PILL_Y_FRACTION, 0.5f).coerceIn(0.06f, 0.88f),
            doneMarkerDuration = doneDur
        )
    }

    fun getDoneMarkerDuration(context: Context): DoneMarkerDuration {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DONE_MARKER_DURATION, DoneMarkerDuration.ONE_MONTH.name)
        return runCatching {
            DoneMarkerDuration.valueOf(raw ?: DoneMarkerDuration.ONE_MONTH.name)
        }.getOrDefault(DoneMarkerDuration.ONE_MONTH)
    }

    fun setDoneMarkerDuration(context: Context, duration: DoneMarkerDuration): TimerPreferences {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DONE_MARKER_DURATION, duration.name)
            .apply()
        return getPreferences(context)
    }

    fun setMinutesPerMarkTenths(context: Context, tenths: Int): TimerPreferences {
        val clamped = tenths.coerceIn(MIN_MINUTES_PER_MARK_TENTHS, MAX_MINUTES_PER_MARK_TENTHS)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MIN_PER_MARK_TENTHS, clamped)
            .apply()
        return getPreferences(context)
    }

    fun setSoundEnabled(context: Context, enabled: Boolean): TimerPreferences {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SOUND_ENABLED, enabled)
            .apply()
        return getPreferences(context)
    }

    fun setVibrationEnabled(context: Context, enabled: Boolean): TimerPreferences {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_VIBRATION_ENABLED, enabled)
            .apply()
        return getPreferences(context)
    }

    fun setShowTimerOnQuestions(context: Context, show: Boolean): TimerPreferences {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_ON_QUESTIONS, show)
            .apply()
        return getPreferences(context)
    }

    fun setLastSuggestedMarks(context: Context, marks: Int?): TimerPreferences {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (marks != null && marks in MIN_MARKS..MAX_MARKS) {
            editor.putInt(KEY_LAST_SUGGESTED_MARKS, marks)
        } else {
            editor.remove(KEY_LAST_SUGGESTED_MARKS)
        }
        editor.apply()
        return getPreferences(context)
    }

    fun setPillPosition(context: Context, onRightEdge: Boolean, yFraction: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PILL_RIGHT_EDGE, onRightEdge)
            .putFloat(KEY_PILL_Y_FRACTION, yFraction.coerceIn(0.06f, 0.88f))
            .apply()
    }

    fun getQuestionScrollY(context: Context, questionId: Long): Int {
        if (questionId <= 0L) return 0
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt("$KEY_SCROLL_Y_PREFIX$questionId", 0)
            .coerceAtLeast(0)
    }

    fun setQuestionScrollY(context: Context, questionId: Long, scrollY: Int) {
        if (questionId <= 0L) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt("$KEY_SCROLL_Y_PREFIX$questionId", scrollY.coerceAtLeast(0))
            .apply()
    }

    fun hasCompletedWelcomeOnboarding(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WELCOME_COMPLETED, false)
    }

    fun setWelcomeOnboardingCompleted(context: Context, completed: Boolean = true) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_WELCOME_COMPLETED, completed)
            .apply()
    }

    fun getLastOpenedQuestionId(context: Context): Long {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_OPENED_QUESTION_ID, -1L)
    }

    fun setLastOpenedQuestionId(context: Context, questionId: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_OPENED_QUESTION_ID, questionId)
            .apply()
    }

    fun formatLastPractisedAgo(lastPractisedAt: Long?, nowMs: Long = System.currentTimeMillis()): String? {
        if (lastPractisedAt == null || lastPractisedAt <= 0L) return null
        val diffMs = (nowMs - lastPractisedAt).coerceAtLeast(0L)
        val days = (diffMs / (24L * 60L * 60L * 1000L)).toInt()
        return when {
            days <= 0 -> "Last practised: Today"
            days == 1 -> "Last practised: 1 day ago"
            else -> "Last practised: $days days ago"
        }
    }

    fun formatDoneAgo(completedAt: Long?, nowMs: Long = System.currentTimeMillis()): String {
        if (completedAt == null || completedAt <= 0L) return "Today"
        val diffMs = (nowMs - completedAt).coerceAtLeast(0L)
        val days = (diffMs / (24L * 60L * 60L * 1000L)).toInt()
        return when {
            days <= 0 -> "Today"
            days == 1 -> "1 day ago"
            else -> "$days days ago"
        }
    }

    fun getPersistedTimer(context: Context): PersistedQuestionTimer {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawStatus = prefs.getString(KEY_TIMER_STATUS, QuestionTimerStatus.IDLE.name)
        val status = runCatching {
            QuestionTimerStatus.valueOf(rawStatus ?: QuestionTimerStatus.IDLE.name)
        }.getOrDefault(QuestionTimerStatus.IDLE)
        return PersistedQuestionTimer(
            questionId = prefs.getLong(KEY_TIMER_QUESTION_ID, -1L),
            marks = prefs.getInt(KEY_TIMER_MARKS, DEFAULT_PICKER_MARKS).coerceIn(MIN_MARKS, MAX_MARKS),
            totalDurationMs = prefs.getLong(KEY_TIMER_TOTAL_MS, 0L).coerceAtLeast(0L),
            endEpochMs = prefs.getLong(KEY_TIMER_END_EPOCH_MS, 0L).coerceAtLeast(0L),
            pausedRemainingMs = prefs.getLong(KEY_TIMER_PAUSED_REMAINING_MS, 0L),
            status = status,
            completionAlerted = prefs.getBoolean(KEY_TIMER_ALERTED, false),
            isOvertime = prefs.getBoolean(KEY_TIMER_IS_OVERTIME, false)
        )
    }

    fun savePersistedTimer(context: Context, state: PersistedQuestionTimer) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_TIMER_QUESTION_ID, state.questionId)
            .putInt(KEY_TIMER_MARKS, state.marks.coerceIn(MIN_MARKS, MAX_MARKS))
            .putLong(KEY_TIMER_TOTAL_MS, state.totalDurationMs.coerceAtLeast(0L))
            .putLong(KEY_TIMER_END_EPOCH_MS, state.endEpochMs.coerceAtLeast(0L))
            .putLong(KEY_TIMER_PAUSED_REMAINING_MS, state.pausedRemainingMs)
            .putString(KEY_TIMER_STATUS, state.status.name)
            .putBoolean(KEY_TIMER_ALERTED, state.completionAlerted)
            .putBoolean(KEY_TIMER_IS_OVERTIME, state.isOvertime)
            .apply()
    }

    fun clearPersistedTimer(context: Context, nextQuestionId: Long = -1L, defaultMarks: Int = DEFAULT_PICKER_MARKS) {
        savePersistedTimer(
            context,
            PersistedQuestionTimer(
                questionId = nextQuestionId,
                marks = defaultMarks.coerceIn(MIN_MARKS, MAX_MARKS),
                totalDurationMs = 0L,
                endEpochMs = 0L,
                pausedRemainingMs = 0L,
                status = QuestionTimerStatus.IDLE,
                completionAlerted = false,
                isOvertime = false
            )
        )
    }

    fun calculateTotalDurationMs(marks: Int, minutesPerMarkTenths: Int): Long {
        val safeMarks = marks.coerceIn(MIN_MARKS, MAX_MARKS)
        val safeTenths = minutesPerMarkTenths.coerceIn(MIN_MINUTES_PER_MARK_TENTHS, MAX_MINUTES_PER_MARK_TENTHS)
        val seconds = (safeMarks * (safeTenths / 10.0) * 60.0).roundToLong().coerceAtLeast(1L)
        return seconds * 1000L
    }

    fun computeRemainingMs(state: PersistedQuestionTimer, nowMs: Long = System.currentTimeMillis()): Long {
        return when (state.status) {
            QuestionTimerStatus.RUNNING -> (state.endEpochMs - nowMs).coerceAtLeast(0L)
            QuestionTimerStatus.PAUSED -> state.pausedRemainingMs.coerceAtLeast(0L)
            QuestionTimerStatus.FINISHED, QuestionTimerStatus.OVERTIME -> 0L
            QuestionTimerStatus.IDLE -> state.totalDurationMs.coerceAtLeast(0L)
        }
    }

    fun computeOvertimeMs(state: PersistedQuestionTimer, nowMs: Long = System.currentTimeMillis()): Long {
        return when (state.status) {
            QuestionTimerStatus.OVERTIME -> (nowMs - state.endEpochMs).coerceAtLeast(0L)
            QuestionTimerStatus.PAUSED -> if (state.isOvertime) (-state.pausedRemainingMs).coerceAtLeast(0L) else 0L
            else -> 0L
        }
    }

    fun computeCompletionSummary(
        state: PersistedQuestionTimer,
        nowMs: Long = System.currentTimeMillis()
    ): TimerCompletionSummary {
        val targetSeconds = (state.totalDurationMs / 1000L).toInt().coerceAtLeast(1)
        val isOver = state.status == QuestionTimerStatus.OVERTIME ||
            (state.status == QuestionTimerStatus.PAUSED && state.isOvertime)
        return if (isOver) {
            val overMs = computeOvertimeMs(state, nowMs)
            val overSec = (overMs / 1000L).toInt().coerceAtLeast(0)
            TimerCompletionSummary(
                questionId = state.questionId,
                elapsedSeconds = targetSeconds + overSec,
                targetSeconds = targetSeconds,
                deltaSeconds = overSec,
                isOvertime = overSec > 0,
                marks = state.marks
            )
        } else if (state.status == QuestionTimerStatus.FINISHED) {
            TimerCompletionSummary(
                questionId = state.questionId,
                elapsedSeconds = targetSeconds,
                targetSeconds = targetSeconds,
                deltaSeconds = 0,
                isOvertime = false,
                marks = state.marks
            )
        } else {
            val remMs = computeRemainingMs(state, nowMs)
            val remSec = ((remMs + 500L) / 1000L).toInt().coerceIn(0, targetSeconds)
            val elapsedSec = (targetSeconds - remSec).coerceAtLeast(0)
            TimerCompletionSummary(
                questionId = state.questionId,
                elapsedSeconds = elapsedSec,
                targetSeconds = targetSeconds,
                deltaSeconds = abs(targetSeconds - elapsedSec),
                isOvertime = false,
                marks = state.marks
            )
        }
    }

    fun timerColorBand(remainingMs: Long, totalDurationMs: Long): TimerColorBand {
        if (totalDurationMs <= 0L) return TimerColorBand.TEAL
        val ratio = (remainingMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
        return when {
            ratio < 0.10f -> TimerColorBand.RED
            ratio < 0.25f -> TimerColorBand.AMBER
            else -> TimerColorBand.TEAL
        }
    }

    fun formatCountdownMs(ms: Long): String {
        if (ms <= 0L) return "00:00"
        val totalSeconds = (ms + 999L) / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    fun formatOvertimeMs(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
        return formatSecondsMmSs(totalSeconds.toInt())
    }

    fun formatSecondsMmSs(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val minutes = safe / 60
        val seconds = safe % 60
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
