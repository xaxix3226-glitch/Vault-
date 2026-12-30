package com.example.ui.screens

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import com.example.data.util.AppThemeMode
import com.example.data.util.LocalPaperDisplayMode
import com.example.ui.theme.StudyVaultTheme

/** Colours of the redesigned home and subject screens. */
internal object VaultColors {
    val Background = Color(0xFFF5F4FA)
    val Ink = Color(0xFF15131F)
    val Muted = Color(0xFF5B586B)
    val Violet = Color(0xFF6D28D9)
    val Indigo = Color(0xFF4F46E5)
    val Night = Color(0xFF191726)
    val NightMuted = Color(0xFFC9C7D8)
    val Amber = Color(0xFFFEF0C7)
    val AmberInk = Color(0xFF7A4A00)
    val Scrim = Color(0x8C0F0C1E)
}

/** These screens are designed light, whatever the app theme is set to. */
@Composable
internal fun VaultTheme(content: @Composable () -> Unit) {
    StudyVaultTheme(themeMode = AppThemeMode.LIGHT, paperDisplayMode = LocalPaperDisplayMode.current) {
        CompositionLocalProvider(LocalContentColor provides VaultColors.Ink, content = content)
    }
}
