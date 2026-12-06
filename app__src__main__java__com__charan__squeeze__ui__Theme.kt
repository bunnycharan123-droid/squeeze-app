package com.charan.squeeze.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.charan.squeeze.Category

/** Theme-dependent neutrals. */
data class Neutrals(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val stroke: Color,
    val text: Color,
    val muted: Color,
    val dark: Boolean,
)

private val DarkNeutrals = Neutrals(
    bg = Color(0xFF07090F),
    surface = Color(0xFF11151F),
    surface2 = Color(0xFF181E2C),
    stroke = Color(0xFF222A3B),
    text = Color(0xFFF4F6FB),
    muted = Color(0xFF8C95AB),
    dark = true,
)

private val LightNeutrals = Neutrals(
    bg = Color(0xFFF5F6FA),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFEEF0F6),
    stroke = Color(0xFFE2E5EE),
    text = Color(0xFF0E1220),
    muted = Color(0xFF6A7287),
    dark = false,
)

val LocalNeutrals = staticCompositionLocalOf { DarkNeutrals }

object Palette {
    // neutrals follow light/dark mode
    val Bg: Color @Composable get() = LocalNeutrals.current.bg
    val Surface: Color @Composable get() = LocalNeutrals.current.surface
    val Surface2: Color @Composable get() = LocalNeutrals.current.surface2
    val Stroke: Color @Composable get() = LocalNeutrals.current.stroke
    val Text: Color @Composable get() = LocalNeutrals.current.text
    val Muted: Color @Composable get() = LocalNeutrals.current.muted
    val isDark: Boolean @Composable get() = LocalNeutrals.current.dark

    // brand colours are the same in both modes
    val Violet = Color(0xFF7C5CFF)
    val Cyan = Color(0xFF22D3EE)
    val Green = Color(0xFF22C98A)
    val Pink = Color(0xFFFF5C8A)
    val Amber = Color(0xFFFFA928)
    val Red = Color(0xFFFF5A5F)
    val Blue = Color(0xFF4C8DFF)

    val Primary = Brush.linearGradient(listOf(Violet, Cyan))
    val HeroColors = listOf(Color(0xFF4F2FEA), Color(0xFF7C5CFF), Color(0xFF1FB6D6))

    fun accent(c: Category?): List<Color> = when (c) {
        Category.PHOTOS -> listOf(Pink, Amber)
        Category.VIDEOS -> listOf(Violet, Color(0xFFB36BFF))
        Category.PDFS -> listOf(Red, Color(0xFFFF8A5C))
        Category.DOCS -> listOf(Blue, Cyan)
        Category.OTHER, null -> listOf(Green, Cyan)
    }
}

private val base = Typography()
private val type = Typography(
    displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp),
    displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
)

@Composable
fun SqueezeTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val n = if (dark) DarkNeutrals else LightNeutrals
    val scheme = if (dark) {
        darkColorScheme(
            primary = Palette.Violet, onPrimary = Color.White, secondary = Palette.Cyan, tertiary = Palette.Green,
            background = n.bg, onBackground = n.text, surface = n.surface, onSurface = n.text,
            surfaceVariant = n.surface2, onSurfaceVariant = n.muted,
            surfaceContainer = n.surface, surfaceContainerHigh = n.surface2, surfaceContainerLow = n.surface,
            surfaceContainerLowest = n.bg, surfaceContainerHighest = n.surface2,
            outline = n.stroke, outlineVariant = n.stroke,
        )
    } else {
        lightColorScheme(
            primary = Palette.Violet, onPrimary = Color.White, secondary = Palette.Cyan, tertiary = Palette.Green,
            background = n.bg, onBackground = n.text, surface = n.surface, onSurface = n.text,
            surfaceVariant = n.surface2, onSurfaceVariant = n.muted,
            surfaceContainer = n.surface, surfaceContainerHigh = n.surface2, surfaceContainerLow = n.surface,
            surfaceContainerLowest = n.bg, surfaceContainerHighest = n.surface2,
            outline = n.stroke, outlineVariant = n.stroke,
        )
    }
    CompositionLocalProvider(LocalNeutrals provides n) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
