package com.example.data.util

import android.content.Context

/** Subjects pinned to the top of the home screen. Stored on the device; not part of backups. */
object SubjectPins {
    private const val PREFS = "studyvault_pins"
    private const val KEY = "pinned_subject_ids"

    fun load(context: Context): Set<Long> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet())
            .orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toSet()

    fun save(context: Context, ids: Set<Long>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY, ids.map { it.toString() }.toSet())
            .apply()
    }
}
