package com.charan.squeeze.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.charan.squeeze.Category

object Palette {
    val Bg = Color(0xFF080B14)
    val Surface = Color(0xFF121726)
    val Surface2 = Color(0xFF1A2135)
    val Stroke = Color(0xFF242C44)
    val Text = Color(0xFFF3F5FB)
    val Muted = Color(0xFF8E97AE)
    val Violet = Color(0xFF7C5CFF)
    val Cyan = Color(0xFF22D3EE)
    val Green = Color(0xFF34E5A1)
    val Pink = Color(0xFFFF5C8A)
    val Amber = Color(0xFFFFB547)
    val Red = Color(0xFFFF5A5F)
    val Blue = Color(0xFF4C8DFF)

    val Primary = Brush.linearGradient(listOf(Violet, Cyan))
    val Hero = Brush.linearGradient(listOf(Color(0xFF5B3DF5), Color(0xFF7C5CFF), Color(0xFF1FB6D6)))

    fun accent(c: Category?): List<Color> = when (c) {
        Category.PHOTOS -> listOf(Pink, Amber)
        Category.VIDEOS -> listOf(Violet, Color(0xFFB36BFF))
        Category.PDFS -> listOf(Red, Color(0xFFFF8A5C))
        Category.DOCS -> listOf(Blue, Cyan)
        Category.OTHER, null -> listOf(Green, Cyan)
    }
}

private val scheme = darkColorScheme(
    primary = Palette.Violet,
    onPrimary = Color.White,
    secondary = Palette.Cyan,
    tertiary = Palette.Green,
    background = Palette.Bg,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text,
    surfaceVariant = Palette.Surface2,
    onSurfaceVariant = Palette.Muted,
    surfaceContainer = Palette.Surface,
    surfaceContainerHigh = Palette.Surface2,
    surfaceContainerLow = Palette.Surface,
    outline = Palette.Stroke,
    outlineVariant = Palette.Stroke,
)

private val base = Typography()
private val type = Typography(
    displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp),
    displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
)

@Composable
fun SqueezeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
