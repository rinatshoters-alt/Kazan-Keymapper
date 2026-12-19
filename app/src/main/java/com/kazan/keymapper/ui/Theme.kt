package com.kazan.keymapper.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object K {
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF0B111B)
    val Surface2 = Color(0xFF121B2B)
    val Outline = Color(0xFF1B2A44)
    val Accent = Color(0xFF3D8BFF)
    val AccentDim = Color(0xFF16346B)
    val Text = Color(0xFFEAF1FF)
    val Muted = Color(0xFF8DA2C0)
    val Danger = Color(0xFFFF5C6C)
    val Ok = Color(0xFF3DDC84)
    val Warn = Color(0xFFFFB84D)
}

private val scheme = darkColorScheme(
    primary = K.Accent,
    onPrimary = Color.White,
    secondary = K.Accent,
    background = K.Bg,
    onBackground = K.Text,
    surface = K.Surface,
    onSurface = K.Text,
    surfaceVariant = K.Surface2,
    onSurfaceVariant = K.Muted,
    outline = K.Outline,
    error = K.Danger
)

@Composable
fun KazanTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
