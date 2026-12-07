package com.intuition.shenzhenpdf.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * All of the app's colours and type live here, so the design pass changes one file.
 */

private val Accent = Color(0xFFE5484D)
private val AccentDark = Color(0xFFFF6369)

private val Light = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5E5),
    onPrimaryContainer = Color(0xFF5C0A10),
    secondary = Color(0xFF5B5B66),
    secondaryContainer = Color(0xFFEDEDF0),
    onSecondaryContainer = Color(0xFF1F1F24),
    background = Color(0xFFF7F7F5),
    onBackground = Color(0xFF1B1B1F),
    surface = Color(0xFFFCFCFB),
    onSurface = Color(0xFF1B1B1F),
    surfaceVariant = Color(0xFFEFEFEC),
    onSurfaceVariant = Color(0xFF5E5E66),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5F5F3),
    surfaceContainer = Color(0xFFF0F0EE),
    surfaceContainerHigh = Color(0xFFEAEAE7),
    surfaceContainerHighest = Color(0xFFE4E4E1),
    outline = Color(0xFFC9C9CF),
    outlineVariant = Color(0xFFE0E0E3),
)

private val Dark = darkColorScheme(
    primary = AccentDark,
    onPrimary = Color(0xFF3B0006),
    primaryContainer = Color(0xFF6B1A20),
    onPrimaryContainer = Color(0xFFFFDADA),
    secondary = Color(0xFFB9B9C4),
    secondaryContainer = Color(0xFF34343B),
    onSecondaryContainer = Color(0xFFE4E4EA),
    background = Color(0xFF121214),
    onBackground = Color(0xFFE6E6EA),
    surface = Color(0xFF18181B),
    onSurface = Color(0xFFE6E6EA),
    surfaceVariant = Color(0xFF26262B),
    onSurfaceVariant = Color(0xFFA5A5AF),
    surfaceContainerLowest = Color(0xFF0E0E10),
    surfaceContainerLow = Color(0xFF1B1B1E),
    surfaceContainer = Color(0xFF202024),
    surfaceContainerHigh = Color(0xFF2A2A2F),
    surfaceContainerHighest = Color(0xFF333339),
    outline = Color(0xFF4A4A52),
    outlineVariant = Color(0xFF2F2F35),
)

/** E-ink: black on white, no tints, every line solid. */
private val Eink = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDDDDD),
    onPrimaryContainer = Color.Black,
    secondary = Color.Black,
    secondaryContainer = Color(0xFFDDDDDD),
    onSecondaryContainer = Color.Black,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color.White,
    onSurfaceVariant = Color.Black,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFEEEEEE),
    outline = Color.Black,
    outlineVariant = Color.Black,
)

private val AppTypography = Typography()

/** Whether the app runs in e-ink mode (no animations, solid colours). */
val LocalEink = staticCompositionLocalOf { false }

@Composable
fun ShenzhenPdfTheme(theme: String, eink: Boolean, content: @Composable () -> Unit) {
    val dark = when (theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val scheme: ColorScheme = when { eink -> Eink; dark -> Dark; else -> Light }
    CompositionLocalProvider(LocalEink provides eink) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
    }
}

/** True when the dark scheme is in use, for the status bar icons. */
@Composable
fun isDarkTheme(theme: String, eink: Boolean): Boolean =
    !eink && when (theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
