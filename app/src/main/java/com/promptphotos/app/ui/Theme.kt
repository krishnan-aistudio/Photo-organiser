package com.promptphotos.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Contact-sheet palette: film black, paper white, grease-pencil red.
private val Light = lightColorScheme(
    primary = Color(0xFFD62D20),
    onPrimary = Color.White,
    secondary = Color(0xFF17181A),
    onSecondary = Color.White,
    background = Color(0xFFFBFBF8),
    onBackground = Color(0xFF141414),
    surface = Color(0xFFFBFBF8),
    onSurface = Color(0xFF141414),
    surfaceVariant = Color(0xFFF0EFEA),
    onSurfaceVariant = Color(0xFF5D5D5A),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF5F4F),
    onPrimary = Color.White,
    secondary = Color(0xFFEFEEE9),
    onSecondary = Color(0xFF17181A),
    background = Color(0xFF111214),
    onBackground = Color(0xFFEFEEE9),
    surface = Color(0xFF111214),
    onSurface = Color(0xFFEFEEE9),
    surfaceVariant = Color(0xFF232427),
    onSurfaceVariant = Color(0xFFA3A29C),
)

@Composable
fun AppTheme(mode: Int = 0, content: @Composable () -> Unit) {
    val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
