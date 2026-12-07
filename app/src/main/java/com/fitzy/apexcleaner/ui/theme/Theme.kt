package com.fitzy.apexcleaner.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Accent = Color(0xFF00C2A8)
val TvViolet = Color(0xFF7C3AED)
val TvObsidian = Color(0xFF0B0E14)
val Warn = Color(0xFFFFB020)
val Bad = Color(0xFFFF5A5F)

private val Dark = darkColorScheme(
    primary = Accent, onPrimary = Color(0xFF00201B), secondary = Color(0xFF7C9CFF),
    background = Color(0xFF0E1417), surface = Color(0xFF131C20),
    surfaceContainerHighest = Color(0xFF1B272C), surfaceContainerHigh = Color(0xFF1B272C),
    surfaceVariant = Color(0xFF26343A), onSurfaceVariant = Color(0xFFA9BAC0), outline = Color(0xFF3B4C53),
)
private val Light = lightColorScheme(
    primary = Color(0xFF00796B), secondary = Color(0xFF3F51B5),
    background = Color(0xFFF6F9FA), surface = Color(0xFFFFFFFF), surfaceContainerHighest = Color(0xFFEAF1F3),
)
// Rounder, calmer cards and buttons; one shape family across the app.
private val ApexShapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(22.dp))

@Composable
fun ApexTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, shapes = ApexShapes, content = content)
}
