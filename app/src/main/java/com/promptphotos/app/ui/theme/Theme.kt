/*
  FILE OVERVIEW
  The design system: brand colours, light and dark Material 3 colour schemes, rounded shapes,
  typography and the AppTheme composable that applies them.
*/

package com.promptphotos.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/** Gallery Organiser design system: teal brand mark and accent, light grey background, white cards, navy text. */
object Brand {
    /** Brand blue (charts and onboarding). */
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
    /** Accent for buttons, links and selected items in the light theme: deep teal, readable on white. */
    val Teal = Color(0xFF0F766E)
    /** Accent in the dark theme: bright teal, readable on navy. */
    val TealBright = Color(0xFF2DD4BF)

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

    /** Gradient behind the logo; same colours as the launcher icon. */
    val heroGradient = Brush.linearGradient(listOf(Color(0xFF19B8A2), Color(0xFF0B5C57)))
    /** Gradient for the splash screen. */
    val splashGradient = Brush.verticalGradient(listOf(Teal, Color(0xFF0B4A46)))
}

/** Light colour scheme (the default design). */
private val Light = lightColorScheme(
    primary = Brand.Teal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5F5EE),
    onPrimaryContainer = Color(0xFF064E46),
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
    primary = Brand.TealBright,
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF0E4F48),
    onPrimaryContainer = Color(0xFFC9F7EE),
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

/** Theme modes saved in settings. */
object ThemeMode {
    /** Follow the phone's light or dark setting. */
    const val SYSTEM = 0
    /** Light. */
    const val LIGHT = 1
    /** Dark. */
    const val DARK = 2
    /** Frosted glass (the default): see-through grey panels over a soft blurred backdrop, mint accents. */
    const val GLASS = 3
}

/** True while the frosted glass theme is on, for the few components that draw glass differently. */
val LocalGlass = staticCompositionLocalOf { false }

/** Frosted glass colours. */
object Glass {
    /** Panel fill: white, mostly see-through, so the backdrop shows through. */
    val Fill = Color(0x2EFFFFFF)
    /** Fill for bars and buttons that float over photos: darker and less see-through, so they stay readable. */
    val FloatingFill = Color(0xEB4E4F55)
    /** Pale mint for text, icons and the active state: light enough to read on the grey glass (blue was not). */
    val Accent = Color(0xFF7DF0C8)
    /** Edge of a panel: brighter at the top, like light catching the glass. */
    val edge = Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x14FFFFFF)))
    /** Thin edge colour for round buttons and bars. */
    val Edge = Color(0x40FFFFFF)
}

/** Frosted glass colour scheme: white text over see-through panels. The backdrop is drawn by [AppTheme]. */
private val GlassScheme = darkColorScheme(
    primary = Glass.Accent,
    onPrimary = Color(0xFF06302A),
    primaryContainer = Color(0xFF1F7A6C),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF7FD4FF),
    onSecondary = Color(0xFF00334A),
    secondaryContainer = Color(0x3DFFFFFF),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFFFFB648),
    background = Color.Transparent,
    onBackground = Color.White,
    surface = Glass.Fill,
    onSurface = Color.White,
    surfaceVariant = Color(0x24FFFFFF),
    onSurfaceVariant = Color(0xFFDCDDE2),
    surfaceTint = Color.Transparent,
    // Menus, dialogs and sheets sit over other content, so they stay solid.
    surfaceContainerLowest = Color(0xFF3C3D42),
    surfaceContainerLow = Color(0xFF47484D),
    surfaceContainer = Color(0xFF4D4E54),
    surfaceContainerHigh = Color(0xFF56575D),
    surfaceContainerHighest = Color(0xFF606167),
    inverseSurface = Color(0xFFF2F2F5),
    inverseOnSurface = Color(0xFF2A2B30),
    inversePrimary = Brand.Teal,
    outline = Color(0x59FFFFFF),
    outlineVariant = Color(0x33FFFFFF),
    error = Color(0xFFFF6B6F),
    onError = Color.White,
)

/** The soft, blurred-wallpaper backdrop behind the glass panels: grey with dark and warm smudges. */
private val glassBackdrop = Modifier.background(
    Brush.verticalGradient(listOf(Color(0xFF8C8D92), Color(0xFF737479), Color(0xFF55565B), Color(0xFF3A3B40)))
).drawBehind {
    /** One soft round smudge, fading out to nothing. */
    fun smudge(c: Color, x: Float, y: Float, r: Float) = drawCircle(
        Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(size.width * x, size.height * y), radius = size.width * r),
        radius = size.width * r, center = Offset(size.width * x, size.height * y),
    )
    smudge(Color(0x66000000), 0.55f, 0.16f, 0.45f)
    smudge(Color(0x40000000), 0.15f, 0.58f, 0.40f)
    smudge(Color(0x33FFFFFF), 0.85f, 0.38f, 0.40f)
    smudge(Color(0x40C8A23A), 0.75f, 0.70f, 0.38f)
    smudge(Color(0x332B6BD6), 0.20f, 0.92f, 0.45f)
    smudge(Color(0x30D2463C), 0.95f, 0.95f, 0.35f)
}

/** Rounder corners for the glass theme, like the pill-shaped quick settings tiles. */
private val GlassShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(34.dp),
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

/** Applies colours, shapes and typography. [mode]: one of [ThemeMode]; glass draws its backdrop behind everything. */
@Composable
fun AppTheme(mode: Int = ThemeMode.GLASS, content: @Composable () -> Unit) {
    val glass = mode == ThemeMode.GLASS
    /** Which scheme to use. */
    val dark = when (mode) { ThemeMode.LIGHT -> false; ThemeMode.DARK, ThemeMode.GLASS -> true; else -> isSystemInDarkTheme() }
    // Status and navigation bar icons: white on dark and glass, dark on light.
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        (view.context as? Activity)?.window?.let { w ->
            WindowCompat.getInsetsController(w, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalGlass provides glass) {
        MaterialTheme(
            colorScheme = if (glass) GlassScheme else if (dark) Dark else Light,
            shapes = if (glass) GlassShapes else AppShapes,
            typography = AppType,
        ) {
            if (glass) Box(Modifier.fillMaxSize().then(glassBackdrop)) { content() } else content()
        }
    }
}
