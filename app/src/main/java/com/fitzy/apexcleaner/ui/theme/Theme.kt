package com.fitzy.apexcleaner.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fitzy.apexcleaner.R

// Obsidian Crest (owner vote 2026-12-24). Every colour in the app comes from here.
val Obsidian = Color(0xFF0B0E14)
val Bar = Color(0xFF0F131C)
val Panel = Color(0xFF121722)
val Raised = Color(0xFF1B2230)
val Edge = Color(0xFF232B3A)
val Ink = Color(0xFFE8ECF4)
val Muted = Color(0xFF98A3B8)
/** Shield green: the main accent, taken from the app icon. */
val Accent = Color(0xFF34E37E)
val OnAccent = Color(0xFF04210F)
val AccentDim = Color(0xFF15332A)
/** Bolt cyan: battery, links and the TV focus border. */
val Bolt = Color(0xFF00F2FE)
val Track = Color(0xFF1E2836)
val Warn = Color(0xFFF59E0B)
val Bad = Color(0xFFFF6B6B)

private val Colors = darkColorScheme(
    primary = Accent, onPrimary = OnAccent, primaryContainer = AccentDim, onPrimaryContainer = Accent,
    secondary = Bolt, onSecondary = Obsidian, secondaryContainer = AccentDim, onSecondaryContainer = Accent,
    tertiary = Bolt, onTertiary = Obsidian,
    background = Obsidian, onBackground = Ink, surface = Obsidian, onSurface = Ink,
    surfaceVariant = Raised, onSurfaceVariant = Muted, surfaceTint = Color.Transparent,
    surfaceContainerLowest = Obsidian, surfaceContainerLow = Panel, surfaceContainer = Bar,
    surfaceContainerHigh = Panel, surfaceContainerHighest = Raised,
    outline = Color(0xFF3A465A), outlineVariant = Edge, error = Bad, onError = Obsidian,
)

/** Outfit for titles, Inter for text, JetBrains Mono for figures. */
val TitleFont = FontFamily(Font(R.font.outfit_semibold, FontWeight.SemiBold))
val BodyFont = FontFamily(Font(R.font.inter_regular, FontWeight.Normal), Font(R.font.inter_semibold, FontWeight.SemiBold))
val NumberFont = FontFamily(Font(R.font.jetbrains_mono_medium, FontWeight.Medium))

private fun title(size: Int, line: Int) = TextStyle(fontFamily = TitleFont, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = line.sp)
private fun body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, color: Color = Color.Unspecified) =
    TextStyle(fontFamily = BodyFont, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, color = color)
private fun figure(size: Int, line: Int) = TextStyle(fontFamily = NumberFont, fontWeight = FontWeight.Medium, fontSize = size.sp, lineHeight = line.sp)

private val ApexType = Typography(
    displayMedium = figure(40, 48), headlineLarge = title(32, 40), headlineMedium = title(28, 36), headlineSmall = figure(24, 32),
    titleLarge = title(20, 28), titleMedium = title(17, 24), titleSmall = body(15, 20, FontWeight.SemiBold),
    bodyLarge = body(16, 24), bodyMedium = body(15, 22), bodySmall = body(13, 18, color = Muted),
    labelLarge = title(15, 20), labelMedium = body(12, 16), labelSmall = body(12, 16),
)

private val ApexShapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(24.dp))

/** Always dark: the owner asked for the obsidian look everywhere, whatever the phone's own setting is. */
@Composable
fun ApexTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = ApexType, shapes = ApexShapes, content = content)
}
