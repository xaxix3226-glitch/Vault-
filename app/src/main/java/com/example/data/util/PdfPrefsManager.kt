package com.example.data.util

import android.content.Context
import org.json.JSONArray

/**
 * Persists per-PDF reading position (last page) and bookmarks across rotation,
 * app restarts, and process death.
 */
object PdfPrefsManager {
    private const val PREFS_NAME = "studyvault_pdf_prefs"
    private fun keyLastPage(id: String) = "last_page_$id"
    private fun keyBookmarks(id: String) = "bookmarks_$id"

    fun getLastPage(context: Context, documentKey: String): Int {
        if (documentKey.isBlank()) return 0
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(keyLastPage(documentKey), 0)
            .coerceAtLeast(0)
    }

    fun setLastPage(context: Context, documentKey: String, pageIndex: Int) {
        if (documentKey.isBlank()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(keyLastPage(documentKey), pageIndex.coerceAtLeast(0))
            .apply()
    }

    fun getBookmarks(context: Context, documentKey: String): List<Int> {
        if (documentKey.isBlank()) return emptyList()
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(keyBookmarks(documentKey), "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    add(arr.optInt(i, -1))
                }
            }.filter { it >= 0 }.distinct().sorted()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun toggleBookmark(context: Context, documentKey: String, pageIndex: Int): List<Int> {
        val current = getBookmarks(context, documentKey).toMutableSet()
        if (current.contains(pageIndex)) {
            current.remove(pageIndex)
        } else {
            current.add(pageIndex)
        }
        val sorted = current.sorted()
        saveBookmarks(context, documentKey, sorted)
        return sorted
    }

    fun removeBookmark(context: Context, documentKey: String, pageIndex: Int): List<Int> {
        val updated = getBookmarks(context, documentKey).filterNot { it == pageIndex }
        saveBookmarks(context, documentKey, updated)
        return updated
    }

    fun deleteDocumentPrefs(context: Context, documentKey: String) {
        if (documentKey.isBlank()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(keyLastPage(documentKey))
            .remove(keyBookmarks(documentKey))
            .apply()
    }

    private fun saveBookmarks(context: Context, documentKey: String, pages: List<Int>) {
        val arr = JSONArray()
        pages.forEach { arr.put(it) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(keyBookmarks(documentKey), arr.toString())
            .apply()
    }
}
