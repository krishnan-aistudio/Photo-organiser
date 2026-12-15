/*
  FILE OVERVIEW
  The design system: brand colours, light and dark Material 3 colour schemes, rounded shapes,
  typography and the AppTheme composable that applies them.
*/

package com.promptphotos.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Gallery Organiser design system: electric blue, cyan, light grey background, white cards, navy text. */
object Brand {
    /** Primary brand blue. */
    val Blue = Color(0xFF1677F2)
    /** Darker blue for gradients and contrast. */
    val BlueDeep = Color(0xFF0B3FB0)
    /** Secondary cyan. */
    val Cyan = Color(0xFF18C3E6)
    /** Dark text colour. */
    val Navy = Color(0xFF0F1B3D)
    /** Light background. */
    val Grey = Color(0xFFF5F7FB)
    /** Secondary text. */
    val Muted = Color(0xFF66708A)
    /** Errors and destructive actions. */
    val Red = Color(0xFFE5484D)
    /** Success / "keep". */
    val Green = Color(0xFF1FA463)
    /** Soft green background. */
    val GreenSoft = Color(0xFFE3F7EC)
    /** Warnings. */
    val Amber = Color(0xFFF5A524)
    /** Accent purple. */
    val Purple = Color(0xFF8B5CF6)

    // Chart colours (photos, videos, screenshots, other, free)
    val ChartPhotos = Blue
    /** Chart colour: videos. */
    val ChartVideos = Color(0xFFE0469B)
    /** Chart colour: screenshots. */
    val ChartShots = Amber
    /** Chart colour: apps & other. */
    val ChartOther = Color(0xFF9AA4BA)
    /** Chart colour: free space. */
    val ChartFree = Color(0xFFE3E8F2)

    /** Gradient for hero cards. */
    val heroGradient = Brush.linearGradient(listOf(Color(0xFF2D9BFF), BlueDeep))
    /** Gradient for the splash screen. */
    val splashGradient = Brush.verticalGradient(listOf(Color(0xFF2D9BFF), BlueDeep))
}

/** Light colour scheme (the default design). */
private val Light = lightColorScheme(
    primary = Brand.Blue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3EEFF),
    onPrimaryContainer = Brand.BlueDeep,
    secondary = Brand.Cyan,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDF6FC),
    onSecondaryContainer = Color(0xFF00566A),
    background = Brand.Grey,
    onBackground = Brand.Navy,
    surface = Color.White,
    onSurface = Brand.Navy,
    surfaceVariant = Color(0xFFEDF1F8),
    onSurfaceVariant = Brand.Muted,
    surfaceContainer = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainerHigh = Color(0xFFF0F3F9),
    outline = Color(0xFFD5DCE8),
    outlineVariant = Color(0xFFE6EBF3),
    error = Brand.Red,
    onError = Color.White,
)

/** Dark colour scheme. */
private val Dark = darkColorScheme(
    primary = Color(0xFF5AA2FF),
    onPrimary = Color(0xFF00214F),
    primaryContainer = Color(0xFF14336B),
    onPrimaryContainer = Color(0xFFD7E5FF),
    secondary = Brand.Cyan,
    onSecondary = Color(0xFF00363F),
    background = Color(0xFF0B1224),
    onBackground = Color(0xFFE6EAF3),
    surface = Color(0xFF141C31),
    onSurface = Color(0xFFE6EAF3),
    surfaceVariant = Color(0xFF1E2840),
    onSurfaceVariant = Color(0xFFA4AEC4),
    surfaceContainer = Color(0xFF141C31),
    surfaceContainerLow = Color(0xFF141C31),
    surfaceContainerHigh = Color(0xFF1B2440),
    outline = Color(0xFF2E3A57),
    outlineVariant = Color(0xFF253049),
    error = Color(0xFFFF6B6F),
    onError = Color.White,
)

/** Rounded corner sizes. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Text styles, slightly bolder headings than Material's defaults. */
private val AppType = Typography().let { t ->
    t.copy(
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 22.sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = 0.1.sp),
    )
}

/** Applies colours, shapes and typography. [mode]: 0 follow the phone, 1 light, 2 dark. */
@Composable
fun AppTheme(mode: Int = 1, content: @Composable () -> Unit) {
    /** Which scheme to use. */
    val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = AppShapes, typography = AppType, content = content)
}
