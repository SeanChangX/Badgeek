package io.github.seanchangx.badgeek.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import io.github.seanchangx.badgeek.data.Accent
import io.github.seanchangx.badgeek.data.ThemeMode

fun onColorFor(c: Color) = if (c.luminance() > 0.5f) Color(0xFF111216) else Color.White

private fun contrast(a: Color, b: Color): Float {
    val l1 = a.luminance(); val l2 = b.luminance()
    return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
}

/**
 * Nudges a colour darker (light theme) or lighter (dark theme) in small HSL steps until text on
 * it and the colour on the background stay readable; presets that already pass are unchanged.
 * Matters for custom colours such as pale yellow.
 */
private fun accessible(accent: Color, bg: Color, darken: Boolean, target: Float = 3f): Color {
    var c = accent
    repeat(40) {
        if (contrast(c, bg) >= target && contrast(c, onColorFor(c)) >= 4.5f) return c
        val hsl = FloatArray(3); androidx.core.graphics.ColorUtils.colorToHSL(c.toArgb(), hsl)
        hsl[2] = (hsl[2] + if (darken) -0.015f else 0.015f).coerceIn(0f, 1f)
        c = Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
    }
    return c
}

/** Neutral surfaces with an accent; close to iOS/Telegram greys rather than tinted Material surfaces. */
fun accentScheme(accent: Color, dark: Boolean): ColorScheme = if (dark) {
    val primary = lerp(accent, Color.White, 0.12f)
    darkColorScheme(
        primary = primary, onPrimary = onColorFor(primary),
        primaryContainer = lerp(accent, Color(0xFF111216), 0.62f), onPrimaryContainer = lerp(accent, Color.White, 0.78f),
        secondary = lerp(accent, Color(0xFFB0B3BA), 0.6f), onSecondary = Color(0xFF111216),
        secondaryContainer = Color(0xFF2A2C33), onSecondaryContainer = Color(0xFFE4E5EA),
        tertiary = primary, onTertiary = onColorFor(primary),
        background = Color(0xFF111216), onBackground = Color(0xFFEDEEF2),
        surface = Color(0xFF111216), onSurface = Color(0xFFEDEEF2),
        surfaceVariant = Color(0xFF24262C), onSurfaceVariant = Color(0xFFA7AAB3),
        surfaceContainerLowest = Color(0xFF0C0D10), surfaceContainerLow = Color(0xFF17181D),
        surfaceContainer = Color(0xFF1C1D22), surfaceContainerHigh = Color(0xFF23252B), surfaceContainerHighest = Color(0xFF2B2D34),
        outline = Color(0xFF4A4D55), outlineVariant = Color(0xFF30323A),
        error = Color(0xFFFF6B6B), onError = Color(0xFF111216),
    )
} else {
    lightColorScheme(
        primary = accent, onPrimary = onColorFor(accent),
        primaryContainer = lerp(accent, Color.White, 0.86f), onPrimaryContainer = lerp(accent, Color.Black, 0.45f),
        secondary = lerp(accent, Color(0xFF5E6168), 0.6f), onSecondary = Color.White,
        secondaryContainer = Color(0xFFECEDF1), onSecondaryContainer = Color(0xFF1B1C20),
        tertiary = accent, onTertiary = onColorFor(accent),
        background = Color(0xFFF6F6F9), onBackground = Color(0xFF15161A),
        surface = Color(0xFFF6F6F9), onSurface = Color(0xFF15161A),
        surfaceVariant = Color(0xFFECEDF1), onSurfaceVariant = Color(0xFF5E6168),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
        surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF0F1F4), surfaceContainerHighest = Color(0xFFE8E9ED),
        outline = Color(0xFFC6C8CE), outlineVariant = Color(0xFFE3E4E8),
        error = Color(0xFFD93025), onError = Color.White,
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp), extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Compose's two presets: [Balanced] (LineBreak.Heading) evens out short titles so none ends on a
 * lone word or character; [Body] (LineBreak.Paragraph) fills lines and only avoids very short
 * last lines, so supporting text takes as few lines as it needs.
 */
private val Balanced = androidx.compose.ui.text.style.LineBreak.Heading
private val Body = androidx.compose.ui.text.style.LineBreak.Paragraph

private val AppTypography = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold, lineBreak = Balanced),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold, lineBreak = Balanced),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold, lineBreak = Balanced),
        bodyLarge = bodyLarge.copy(lineBreak = Body),
        bodyMedium = bodyMedium.copy(lineBreak = Body),
        bodySmall = bodySmall.copy(lineBreak = Body),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun BadgeekTheme(
    mode: ThemeMode = ThemeMode.System,
    color: Long = Accent.Red.argb,
    dynamic: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val ctx = LocalContext.current
    val scheme = if (dynamic) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else {
        accentScheme(accessible(Color(color), if (dark) Color(0xFF111216) else Color(0xFFF6F6F9), darken = !dark), dark)
    }
    MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
}
