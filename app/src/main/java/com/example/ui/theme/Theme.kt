package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.util.AppThemeMode
import com.example.data.util.LocalPaperDisplayMode
import com.example.data.util.PaperDisplayMode

private val LightColorScheme = lightColorScheme(
    primary = DeepTeal,
    onPrimary = Color.White,
    primaryContainer = LightTeal,
    onPrimaryContainer = InkText,
    secondary = WarmAmber,
    onSecondary = OnAmberText,
    secondaryContainer = LightAmber,
    onSecondaryContainer = OnAmberText,
    tertiary = DarkTeal,
    onTertiary = Color.White,
    tertiaryContainer = LightSuccess,
    onTertiaryContainer = SuccessGreen,
    background = CanvasBackground,
    onBackground = InkText,
    surface = CardSurface,
    onSurface = InkText,
    surfaceVariant = Color(0xFFECEFE9),
    onSurfaceVariant = MutedText,
    outline = LineBorder,
    outlineVariant = LineBorder,
    error = DangerRed,
    onError = Color.White,
    errorContainer = LightDanger,
    onErrorContainer = DangerRed
)

private val DarkColorScheme = darkColorScheme(
    primary = DeepTealLight,
    onPrimary = Color(0xFF003732),
    primaryContainer = DarkTeal,
    onPrimaryContainer = LightTeal,
    secondary = WarmAmber,
    onSecondary = OnAmberText,
    secondaryContainer = Color(0xFF5A3900),
    onSecondaryContainer = LightAmber,
    tertiary = DeepTeal,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF144225),
    onTertiaryContainer = LightSuccess,
    background = DarkBackground,
    onBackground = DarkInkText,
    surface = DarkCardSurface,
    onSurface = DarkInkText,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkMutedText,
    outline = DarkLineBorder,
    outlineVariant = DarkLineBorder,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF691A16),
    onErrorContainer = LightDanger
)

val StudyVaultShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun StudyVaultTheme(
    themeMode: AppThemeMode = AppThemeMode.LIGHT,
    paperDisplayMode: PaperDisplayMode = PaperDisplayMode.NORMAL,
    darkTheme: Boolean = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    },
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    CompositionLocalProvider(LocalPaperDisplayMode provides paperDisplayMode) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = StudyVaultShapes,
            content = content
        )
    }
}
