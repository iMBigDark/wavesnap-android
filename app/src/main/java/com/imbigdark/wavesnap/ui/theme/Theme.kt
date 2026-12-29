package com.imbigdark.wavesnap.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val WaveCyan = Color(0xFF38BDF8)
val WaveViolet = Color(0xFFA78BFA)
val WaveDeep = Color(0xFF0A0F1A)
val WaveSurface = Color(0xFF131B2E)
val WaveSurfaceHigh = Color(0xFF1C2742)
val WaveTextPrimary = Color(0xFFF1F5F9)
val WaveTextSecondary = Color(0xFF94A3B8)

private val WaveDarkColors = darkColorScheme(
    primary = WaveCyan,
    secondary = WaveViolet,
    background = WaveDeep,
    surface = WaveSurface,
    surfaceVariant = WaveSurfaceHigh,
    onPrimary = Color(0xFF031525),
    onSecondary = Color(0xFF190C30),
    onBackground = WaveTextPrimary,
    onSurface = WaveTextPrimary,
    onSurfaceVariant = WaveTextSecondary,
)

@Composable
fun WaveSnapTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WaveDarkColors,
        content = content,
    )
}
