package com.example.data.util

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupPrefsState(
    val autoBackupEnabled: Boolean = false,
    val folderUri: String? = null,
    val folderDisplayName: String? = null,
    val lastBackupAt: Long = 0L,
    val questionsAddedSinceBackup: Int = 0,
    val firstDataCreatedAt: Long = 0L,
    val hasShownUninstallWarning: Boolean = false,
    val reminderDismissedAt: Long = 0L
) {
    fun formattedLastBackup(): String = BackupPreferences.formatLastBackupDate(lastBackupAt)
}

object BackupPreferences {
    private const val PREFS_NAME = "studyvault_backup_prefs"
    private const val KEY_AUTO_ENABLED = "auto_backup_enabled"
    private const val KEY_FOLDER_URI = "backup_folder_uri"
    private const val KEY_FOLDER_NAME = "backup_folder_display_name"
    private const val KEY_LAST_BACKUP_AT = "last_backup_at"
    private const val KEY_QUESTIONS_SINCE_BACKUP = "questions_added_since_backup"
    private const val KEY_FIRST_DATA_CREATED_AT = "first_data_created_at"
    private const val KEY_UNINSTALL_WARNING_SHOWN = "uninstall_warning_shown"
    private const val KEY_REMINDER_DISMISSED_AT = "reminder_dismissed_at"

    const val AUTO_BACKUP_INTERVAL_DAYS = 7L
    const val AUTO_BACKUP_QUESTION_THRESHOLD = 10
    const val REMINDER_NO_BACKUP_DAYS = 14L
    const val MAX_AUTO_BACKUP_FILES = 3
    private const val MILLIS_PER_DAY = 86_400_000L

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getState(context: Context): BackupPrefsState {
        val p = prefs(context)
        return BackupPrefsState(
            autoBackupEnabled = p.getBoolean(KEY_AUTO_ENABLED, false),
            folderUri = p.getString(KEY_FOLDER_URI, null),
            folderDisplayName = p.getString(KEY_FOLDER_NAME, null),
            lastBackupAt = p.getLong(KEY_LAST_BACKUP_AT, 0L),
            questionsAddedSinceBackup = p.getInt(KEY_QUESTIONS_SINCE_BACKUP, 0),
            firstDataCreatedAt = p.getLong(KEY_FIRST_DATA_CREATED_AT, 0L),
            hasShownUninstallWarning = p.getBoolean(KEY_UNINSTALL_WARNING_SHOWN, false),
            reminderDismissedAt = p.getLong(KEY_REMINDER_DISMISSED_AT, 0L)
        )
    }

    fun setAutoBackupEnabled(context: Context, enabled: Boolean): BackupPrefsState {
        prefs(context).edit().putBoolean(KEY_AUTO_ENABLED, enabled).apply()
        return getState(context)
    }

    fun setBackupFolder(context: Context, uriString: String?, displayName: String?): BackupPrefsState {
        prefs(context).edit()
            .putString(KEY_FOLDER_URI, uriString)
            .putString(KEY_FOLDER_NAME, displayName)
            .apply()
        return getState(context)
    }

    fun markBackupSucceeded(context: Context, timestamp: Long = System.currentTimeMillis()): BackupPrefsState {
        prefs(context).edit()
            .putLong(KEY_LAST_BACKUP_AT, timestamp)
            .putInt(KEY_QUESTIONS_SINCE_BACKUP, 0)
            .apply()
        return getState(context)
    }

    fun recordQuestionAdded(context: Context, now: Long = System.currentTimeMillis()): BackupPrefsState {
        val p = prefs(context)
        val currentCount = p.getInt(KEY_QUESTIONS_SINCE_BACKUP, 0)
        val firstCreated = p.getLong(KEY_FIRST_DATA_CREATED_AT, 0L)
        p.edit().apply {
            putInt(KEY_QUESTIONS_SINCE_BACKUP, currentCount + 1)
            if (firstCreated == 0L) {
                putLong(KEY_FIRST_DATA_CREATED_AT, now)
            }
        }.apply()
        return getState(context)
    }

    fun ensureFirstDataCreatedAt(context: Context, hasData: Boolean, now: Long = System.currentTimeMillis()): BackupPrefsState {
        val p = prefs(context)
        if (hasData && p.getLong(KEY_FIRST_DATA_CREATED_AT, 0L) == 0L) {
            p.edit().putLong(KEY_FIRST_DATA_CREATED_AT, now).apply()
        }
        return getState(context)
    }

    fun markUninstallWarningShown(context: Context): BackupPrefsState {
        prefs(context).edit().putBoolean(KEY_UNINSTALL_WARNING_SHOWN, true).apply()
        return getState(context)
    }

    fun dismissReminder(context: Context, now: Long = System.currentTimeMillis()): BackupPrefsState {
        prefs(context).edit().putLong(KEY_REMINDER_DISMISSED_AT, now).apply()
        return getState(context)
    }

    fun isAutoBackupDue(
        state: BackupPrefsState,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        if (!state.autoBackupEnabled || state.folderUri.isNullOrBlank()) return false
        val daysDue = state.lastBackupAt == 0L ||
            (now - state.lastBackupAt) >= AUTO_BACKUP_INTERVAL_DAYS * MILLIS_PER_DAY
        val questionsDue = state.questionsAddedSinceBackup >= AUTO_BACKUP_QUESTION_THRESHOLD
        return daysDue || questionsDue
    }

    fun shouldShowFourteenDayReminder(
        state: BackupPrefsState,
        hasAnyData: Boolean,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        if (!hasAnyData) return false
        if (state.reminderDismissedAt > 0L && (now - state.reminderDismissedAt) < MILLIS_PER_DAY) {
            return false
        }
        val thresholdMs = REMINDER_NO_BACKUP_DAYS * MILLIS_PER_DAY
        return if (state.lastBackupAt > 0L) {
            (now - state.lastBackupAt) >= thresholdMs
        } else {
            state.firstDataCreatedAt > 0L && (now - state.firstDataCreatedAt) >= thresholdMs
        }
    }

    fun formatLastBackupDate(lastBackupAt: Long): String {
        if (lastBackupAt <= 0L) return "Last backup: Never"
        val formatted = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(lastBackupAt))
        return "Last backup: $formatted"
    }
}
