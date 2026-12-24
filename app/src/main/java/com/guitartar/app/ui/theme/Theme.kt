package com.guitartar.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF8B5E34),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCC0),
    onPrimaryContainer = Color(0xFF2E1500),
    secondary = Color(0xFF6F5B45),
    background = Color(0xFFFFF8F2),
    surface = Color(0xFFFFF8F2),
    surfaceVariant = Color(0xFFF2E0D0),
    onSurface = Color(0xFF221A12),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF2B37A),
    onPrimary = Color(0xFF4A2A0B),
    primaryContainer = Color(0xFF603F1F),
    onPrimaryContainer = Color(0xFFFFDCC0),
    secondary = Color(0xFFDDC2A2),
    background = Color(0xFF1A130E),
    surface = Color(0xFF1A130E),
    surfaceVariant = Color(0xFF3A2E24),
    onSurface = Color(0xFFEFE0D4),
)

@Composable
fun GuitarTarTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
