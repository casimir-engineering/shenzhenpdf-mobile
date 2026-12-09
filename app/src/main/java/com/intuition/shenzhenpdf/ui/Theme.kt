package com.intuition.shenzhenpdf.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.SzPdfExtrasDark
import com.intuition.shenzhenpdf.core.ui.SzPdfExtrasEink
import com.intuition.shenzhenpdf.core.ui.SzPdfExtrasLight

/* The app's colours, type and shapes (docs/DESIGN.md §§ 3–6). Extra tokens live in :core's SzPdfTheme.kt. */

object SzPdfColors {
    val light = lightColorScheme(
        primary = Color(0xFF0B66D9), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDBE8FC), onPrimaryContainer = Color(0xFF0A3E80),
        secondary = Color(0xFF0B66D9), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDBE8FC), onSecondaryContainer = Color(0xFF0A3E80),
        tertiary = Color(0xFF0B66D9), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFDBE8FC), onTertiaryContainer = Color(0xFF0A3E80),
        error = Color(0xFFC01C28), onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFBE0E0), onErrorContainer = Color(0xFF7A0F16),
        background = Color(0xFFFAFAFB), onBackground = Color(0xFF1E1E22),
        surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1E1E22),
        surfaceVariant = Color(0xFFE4E4E8), onSurfaceVariant = Color(0xFF5E5E66),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF4F4F6),
        surfaceContainer = Color(0xFFEBEBED), surfaceContainerHigh = Color(0xFFE4E4E8),
        surfaceContainerHighest = Color(0xFFDADADF),
        surfaceBright = Color(0xFFFFFFFF), surfaceDim = Color(0xFFDADADF),
        outline = Color(0xFF8E8E96), outlineVariant = Color(0xFFE2E2E6),
        inverseSurface = Color(0xFF2E2E32), inverseOnSurface = Color(0xFFF4F4F6),
        inversePrimary = Color(0xFF99C1F1), scrim = Color(0x52000000),
    )
    val dark = darkColorScheme(
        primary = Color(0xFF66A8FF), onPrimary = Color(0xFF0A2A55),
        primaryContainer = Color(0xFF1C3A63), onPrimaryContainer = Color(0xFFD4E5FF),
        secondary = Color(0xFF66A8FF), onSecondary = Color(0xFF0A2A55),
        secondaryContainer = Color(0xFF1C3A63), onSecondaryContainer = Color(0xFFD4E5FF),
        tertiary = Color(0xFF66A8FF), onTertiary = Color(0xFF0A2A55),
        tertiaryContainer = Color(0xFF1C3A63), onTertiaryContainer = Color(0xFFD4E5FF),
        error = Color(0xFFFF8A80), onError = Color(0xFF3B0A0A),
        errorContainer = Color(0xFF5C1A1D), onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF222226), onBackground = Color(0xFFF4F4F6),
        surface = Color(0xFF1D1D20), onSurface = Color(0xFFF4F4F6),
        surfaceVariant = Color(0xFF36363A), onSurfaceVariant = Color(0xFFA6A6AF),
        surfaceContainerLowest = Color(0xFF18181B), surfaceContainerLow = Color(0xFF26262A),
        surfaceContainer = Color(0xFF2E2E32), surfaceContainerHigh = Color(0xFF36363A),
        surfaceContainerHighest = Color(0xFF404045),
        surfaceBright = Color(0xFF404045), surfaceDim = Color(0xFF18181B),
        outline = Color(0xFF7A7A82), outlineVariant = Color(0xFF38383D),
        inverseSurface = Color(0xFFEDEDF0), inverseOnSurface = Color(0xFF1D1D20),
        inversePrimary = Color(0xFF0B66D9), scrim = Color(0x8F000000),
    )
    private val K = Color(0xFF000000)
    private val W = Color(0xFFFFFFFF)
    val eink = lightColorScheme(
        primary = K, onPrimary = W, primaryContainer = K, onPrimaryContainer = W,
        secondary = K, onSecondary = W, secondaryContainer = K, onSecondaryContainer = W,
        tertiary = K, onTertiary = W, tertiaryContainer = K, onTertiaryContainer = W,
        error = K, onError = W, errorContainer = W, onErrorContainer = K,
        background = W, onBackground = K, surface = W, onSurface = K,
        surfaceVariant = W, onSurfaceVariant = K,
        surfaceContainerLowest = W, surfaceContainerLow = W, surfaceContainer = W,
        surfaceContainerHigh = W, surfaceContainerHighest = W, surfaceBright = W, surfaceDim = W,
        outline = K, outlineVariant = K, inverseSurface = K, inverseOnSurface = W,
        inversePrimary = W, scrim = Color(0x00000000),
    )
    /** Dark with Android's "High contrast text". */
    val contrastDark = dark.copy(
        background = Color(0xFF000000), surface = Color(0xFF000000), onSurface = W,
        onSurfaceVariant = Color(0xFFD4D4DA), outline = Color(0x99FFFFFF), outlineVariant = Color(0x99FFFFFF),
        primary = Color(0xFF9AC6FF),
    )
}

private fun style(size: Int, line: Int, weight: FontWeight) = TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

val SzPdfType = Typography(
    headlineSmall = style(24, 32, FontWeight.Normal),
    titleLarge = style(22, 28, FontWeight.Normal),
    titleMedium = style(16, 24, FontWeight.Medium),
    titleSmall = style(14, 20, FontWeight.Medium),
    bodyLarge = style(16, 22, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(12, 16, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.Medium),
    labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(11, 14, FontWeight.Medium),
)

/** E-ink: every style 1 sp larger and one weight heavier, so hierarchy reads without greys. */
private val SzPdfTypeEink: Typography = SzPdfType.run {
    fun TextStyle.up(): TextStyle = copy(
        fontSize = fontSize.plus1(), lineHeight = lineHeight.plus1(),
        fontWeight = FontWeight(((fontWeight ?: FontWeight.Normal).weight + 100).coerceAtMost(900)),
    )
    Typography(
        headlineSmall = headlineSmall.up(), titleLarge = titleLarge.up(), titleMedium = titleMedium.up(),
        titleSmall = titleSmall.up(), bodyLarge = bodyLarge.up(), bodyMedium = bodyMedium.up(), bodySmall = bodySmall.up(),
        labelLarge = labelLarge.up(), labelMedium = labelMedium.up(), labelSmall = labelSmall.up(),
    )
}

private fun TextUnit.plus1(): TextUnit = (value + 1f).sp

val SzShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ShenzhenPdfTheme(theme: String, eink: Boolean, content: @Composable () -> Unit) {
    val dark = when (theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val highContrast = dark && !eink && highContrastText(LocalContext.current)
    val scheme: ColorScheme = when {
        eink -> SzPdfColors.eink
        highContrast -> SzPdfColors.contrastDark
        dark -> SzPdfColors.dark
        else -> SzPdfColors.light
    }
    val extras = when { eink -> SzPdfExtrasEink; dark -> SzPdfExtrasDark; else -> SzPdfExtrasLight }
    CompositionLocalProvider(LocalEink provides eink, LocalSzPdf provides extras) {
        MaterialTheme(colorScheme = scheme, typography = if (eink) SzPdfTypeEink else SzPdfType, shapes = SzShapes) {
            if (eink) CompositionLocalProvider(
                // No ripples on e-ink: they smear and ghost.
                androidx.compose.foundation.LocalIndication provides NoIndication,
                androidx.compose.material3.LocalRippleConfiguration provides null,
                content = content,
            ) else content()
        }
    }
}

/** Android's "High contrast text" accessibility setting (hidden API; read through Settings.Secure). */
private fun highContrastText(context: android.content.Context): Boolean =
    runCatching { android.provider.Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1 }.getOrDefault(false)

/** True when the dark scheme is in use, for the status bar icons. */
@Composable
fun isDarkTheme(theme: String, eink: Boolean): Boolean =
    !eink && when (theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }

/** Pressing draws nothing (e-ink). */
private object NoIndication : androidx.compose.foundation.IndicationNodeFactory {
    override fun create(interactionSource: androidx.compose.foundation.interaction.InteractionSource): androidx.compose.ui.node.DelegatableNode =
        object : androidx.compose.ui.Modifier.Node() {}
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 7
}
