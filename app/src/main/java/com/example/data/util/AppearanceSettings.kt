package com.example.data.util

import android.content.Context
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class PaperDisplayMode(val label: String, val description: String) {
    NORMAL("Normal", "Original page colours with clear white paper background."),
    DIM("Dim", "Lower brightness with a warm tint for comfortable night reading."),
    INVERT("Invert", "Dark background with inverted ink (note: diagrams and photos will invert too).")
}

val LocalPaperDisplayMode = compositionLocalOf { PaperDisplayMode.NORMAL }

object AppearanceSettings {

    private const val PREFS_NAME = "studyvault_appearance_prefs"
    private const val KEY_THEME_MODE = "app_theme_mode"
    private const val KEY_PAPER_MODE = "paper_display_mode"

    fun getAppThemeMode(context: Context): AppThemeMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_THEME_MODE, AppThemeMode.LIGHT.name)
        return AppThemeMode.entries.firstOrNull { it.name == raw } ?: AppThemeMode.LIGHT
    }

    fun setAppThemeMode(context: Context, mode: AppThemeMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, mode.name)
            .apply()
    }

    fun getPaperDisplayMode(context: Context): PaperDisplayMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PAPER_MODE, PaperDisplayMode.NORMAL.name)
        return PaperDisplayMode.entries.firstOrNull { it.name == raw } ?: PaperDisplayMode.NORMAL
    }

    fun setPaperDisplayMode(context: Context, mode: PaperDisplayMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PAPER_MODE, mode.name)
            .apply()
    }

    /**
     * Returns a display-time ColorFilter. Stored image files on disk are never altered.
     */
    fun paperColorFilter(mode: PaperDisplayMode): ColorFilter? {
        return when (mode) {
            PaperDisplayMode.NORMAL -> null
            PaperDisplayMode.DIM -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.78f, 0f, 0f, 0f, 0f,
                        0f, 0.72f, 0f, 0f, 0f,
                        0f, 0f, 0.60f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            PaperDisplayMode.INVERT -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
    }

    fun paperSheetBackground(mode: PaperDisplayMode): Color {
        return when (mode) {
            PaperDisplayMode.NORMAL -> Color.White
            PaperDisplayMode.DIM -> Color(0xFFC7B79A)
            PaperDisplayMode.INVERT -> Color(0xFF141414)
        }
    }

    fun paperWarmScrim(mode: PaperDisplayMode): Color? {
        return when (mode) {
            PaperDisplayMode.DIM -> Color(0xFF78350F).copy(alpha = 0.08f)
            else -> null
        }
    }
}
