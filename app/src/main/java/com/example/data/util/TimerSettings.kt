package com.example.data.util

import android.content.Context
import java.util.Locale
import kotlin.math.roundToLong

enum class QuestionTimerStatus {
    IDLE,
    RUNNING,
    PAUSED,
    FINISHED
}

data class TimerPreferences(
    val minutesPerMarkTenths: Int = TimerSettings.DEFAULT_MINUTES_PER_MARK_TENTHS,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val showTimerOnQuestions: Boolean = true,
    val lastSuggestedMarks: Int? = null,
    val pillOnRightEdge: Boolean = true,
    val pillYFraction: Float = 0.5f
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
    val completionAlerted: Boolean = false
)

enum class TimerColorBand {
    TEAL,
    AMBER,
    RED
}

/**
 * Manages timer settings, floating pill dock position, last suggested marks,
 * and wall-clock-backed countdown state across screen locks, navigation, rotation,
 * and process death.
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

    fun getPreferences(context: Context): TimerPreferences {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val tenths = prefs.getInt(KEY_MIN_PER_MARK_TENTHS, DEFAULT_MINUTES_PER_MARK_TENTHS)
            .coerceIn(MIN_MINUTES_PER_MARK_TENTHS, MAX_MINUTES_PER_MARK_TENTHS)
        val suggested = prefs.getInt(KEY_LAST_SUGGESTED_MARKS, -1)
            .takeIf { it in MIN_MARKS..MAX_MARKS }
        return TimerPreferences(
            minutesPerMarkTenths = tenths,
            soundEnabled = prefs.getBoolean(KEY_SOUND_ENABLED, true),
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION_ENABLED, true),
            showTimerOnQuestions = prefs.getBoolean(KEY_SHOW_ON_QUESTIONS, true),
            lastSuggestedMarks = suggested,
            pillOnRightEdge = prefs.getBoolean(KEY_PILL_RIGHT_EDGE, true),
            pillYFraction = prefs.getFloat(KEY_PILL_Y_FRACTION, 0.5f).coerceIn(0.06f, 0.88f)
        )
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
            pausedRemainingMs = prefs.getLong(KEY_TIMER_PAUSED_REMAINING_MS, 0L).coerceAtLeast(0L),
            status = status,
            completionAlerted = prefs.getBoolean(KEY_TIMER_ALERTED, false)
        )
    }

    fun savePersistedTimer(context: Context, state: PersistedQuestionTimer) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_TIMER_QUESTION_ID, state.questionId)
            .putInt(KEY_TIMER_MARKS, state.marks.coerceIn(MIN_MARKS, MAX_MARKS))
            .putLong(KEY_TIMER_TOTAL_MS, state.totalDurationMs.coerceAtLeast(0L))
            .putLong(KEY_TIMER_END_EPOCH_MS, state.endEpochMs.coerceAtLeast(0L))
            .putLong(KEY_TIMER_PAUSED_REMAINING_MS, state.pausedRemainingMs.coerceAtLeast(0L))
            .putString(KEY_TIMER_STATUS, state.status.name)
            .putBoolean(KEY_TIMER_ALERTED, state.completionAlerted)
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
                completionAlerted = false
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
            QuestionTimerStatus.FINISHED -> 0L
            QuestionTimerStatus.IDLE -> state.totalDurationMs.coerceAtLeast(0L)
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
}
