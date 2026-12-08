package com.mignnlapin.jilu.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Blue = Color(0xFF1E88E5)
private val BlueDark = Color(0xFF90CAF9)
private val Green = Color(0xFF2E7D32)

private val LightColors = lightColorScheme(
    primary = Blue,
    secondary = Green,
    background = Color(0xFFF7F8FA),
    surface = Color.White
)

private val DarkColors = darkColorScheme(
    primary = BlueDark,
    secondary = Color(0xFF81C784),
    background = Color(0xFF101214),
    surface = Color(0xFF1A1D21)
)

@Composable
fun JiLuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content
    )
}
