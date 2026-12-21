package com.fitzy.apexcleaner.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.fitzy.apexcleaner.R
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Accent = Color(0xFF00C2A8)
// TV now matches the phone (owner vote 2026-12-07): same teal focus accent and dark background.
val TvAccent = Accent
val TvBackground = Color(0xFF0B0E14)
val Warn = Color(0xFFFFB020)
val Bad = Color(0xFFFF5A5F)

private val Dark = darkColorScheme(
    primary = Accent, onPrimary = Color(0xFF00201B), secondary = Color(0xFF7C9CFF),
    // Obsidian canvas and panels (owner request 2026-12-21), same family as the Location Spoof card.
    background = Color(0xFF0B0E14), surface = Color(0xFF0F131C), surfaceContainer = Color(0xFF0F131C),
    surfaceContainerHighest = Color(0xFF121722), surfaceContainerHigh = Color(0xFF121722), surfaceContainerLow = Color(0xFF0F131C),
    surfaceVariant = Color(0xFF1B2230), onSurfaceVariant = Color(0xFF8D97AB), outline = Color(0xFF2A3242),
)
private val Light = lightColorScheme(
    primary = Color(0xFF00796B), secondary = Color(0xFF3F51B5),
    background = Color(0xFFF6F9FA), surface = Color(0xFFFFFFFF), surfaceContainerHighest = Color(0xFFEAF1F3),
)
// Rounder, calmer cards and buttons; one shape family across the app.
/** Outfit SemiBold for titles, JetBrains Mono for figures (owner vote 2026-12-07). Body text keeps the phone's own font. */
val TitleFont = FontFamily(Font(R.font.outfit_semibold, FontWeight.SemiBold))
val NumberFont = FontFamily(Font(R.font.jetbrains_mono_medium, FontWeight.Medium))
private val Base = Typography()
private val ApexType = Typography(
    headlineMedium = Base.headlineMedium.copy(fontFamily = TitleFont),
    headlineSmall = Base.headlineSmall.copy(fontFamily = NumberFont),
    titleLarge = Base.titleLarge.copy(fontFamily = TitleFont),
    titleMedium = Base.titleMedium.copy(fontFamily = TitleFont),
    titleSmall = Base.titleSmall.copy(fontFamily = TitleFont),
    labelLarge = Base.labelLarge.copy(fontFamily = TitleFont),
)

private val ApexShapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(22.dp))

@Composable
fun ApexTheme(content: @Composable () -> Unit) {
    // Obsidian everywhere (Luke, 2026-12-21): ignore the system light setting.
    MaterialTheme(colorScheme = Dark, typography = ApexType, shapes = ApexShapes, content = content)
}

/** Obsidian card: panel fill with a hairline border, one shape family. Used by every screen card. */
@Composable
fun ApexCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F131C)),
        border = BorderStroke(1.dp, Color(0xFF2A3242)),
        content = content,
    )
}
