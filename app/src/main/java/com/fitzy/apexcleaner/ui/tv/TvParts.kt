@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.fitzy.apexcleaner.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import com.fitzy.apexcleaner.ui.focusFeedback
import com.fitzy.apexcleaner.ui.theme.Accent
import com.fitzy.apexcleaner.ui.theme.BodyFont
import com.fitzy.apexcleaner.ui.theme.Bolt
import com.fitzy.apexcleaner.ui.theme.Edge
import com.fitzy.apexcleaner.ui.theme.Ink
import com.fitzy.apexcleaner.ui.theme.Muted
import com.fitzy.apexcleaner.ui.theme.NumberFont
import com.fitzy.apexcleaner.ui.theme.Obsidian
import com.fitzy.apexcleaner.ui.theme.OnAccent
import com.fitzy.apexcleaner.ui.theme.Panel
import com.fitzy.apexcleaner.ui.theme.Raised
import com.fitzy.apexcleaner.ui.theme.TitleFont

/** Every focusable thing grows 5% AND gets a 3dp cyan border (spec: >=1.03x or >=2dp). */
private const val FocusScale = 1.05f
private val PanelShape = RoundedCornerShape(16.dp)
private val FocusBorder = Border(BorderStroke(3.dp, Bolt), shape = PanelShape)

/** Room for the focus border and growth at the ends of a row, which would otherwise be cut off. */
internal val TvInset = 16.dp

private val Base = Typography()
private fun TextStyle.title() = copy(fontFamily = TitleFont, fontWeight = FontWeight.SemiBold)
private fun TextStyle.text(color: Color = Color.Unspecified) = copy(fontFamily = BodyFont, fontWeight = FontWeight.Normal, letterSpacing = 0.sp, color = color)
private fun TextStyle.figure() = copy(fontFamily = NumberFont, fontWeight = FontWeight.Medium, letterSpacing = 0.sp)
private val TvType = Typography(
    displayMedium = Base.displayMedium.figure(), displaySmall = Base.displaySmall.title(),
    headlineMedium = Base.headlineMedium.figure(), headlineSmall = Base.headlineSmall.figure(),
    titleLarge = Base.titleLarge.title(), titleMedium = Base.titleMedium.title(), labelLarge = Base.labelLarge.title(),
    bodyLarge = Base.bodyLarge.text(Muted), bodyMedium = Base.bodyMedium.text(Muted), bodySmall = Base.bodySmall.text(Muted),
)

@Composable
internal fun TvTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = Accent, onPrimary = OnAccent, background = Obsidian, surface = Obsidian, onSurface = Ink, onBackground = Ink),
    typography = TvType, content = content,
)

@Composable
internal fun TvPanel(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(
    onClick = onClick, modifier = modifier.focusFeedback(), shape = CardDefaults.shape(PanelShape),
    colors = CardDefaults.colors(containerColor = Panel, contentColor = Ink, focusedContainerColor = Raised, focusedContentColor = Ink, pressedContainerColor = Raised, pressedContentColor = Ink),
    scale = CardDefaults.scale(focusedScale = FocusScale),
    border = CardDefaults.border(border = Border(BorderStroke(1.dp, Edge), shape = PanelShape), focusedBorder = FocusBorder, pressedBorder = FocusBorder),
) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content) }

/** Title, one figure or state, one line of help. ON reads green, OFF reads grey. */
@Composable
internal fun StatCard(title: String, value: String, sub: String, onClick: () -> Unit) = TvPanel(onClick, Modifier.width(256.dp)) {
    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(value, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = when (value) { "ON", "ACTIVE" -> Accent; "OFF" -> Muted; else -> Ink })
    Text(sub, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
}

@Composable
internal fun TvRow(content: LazyListScope.() -> Unit) =
    LazyRow(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(horizontal = TvInset), content = content)

@Composable
internal fun TvHeading(text: String) = Text(text, Modifier.padding(horizontal = TvInset), style = MaterialTheme.typography.titleLarge)

@Composable
internal fun TvNote(text: String) = Text(text, Modifier.padding(horizontal = TvInset), style = MaterialTheme.typography.bodyLarge)

/** [main] is the one bright button on the screen (Safe Clean). */
@Composable
internal fun TvButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, main: Boolean = false, figure: String? = null) = Button(
    onClick = onClick, modifier = modifier.height(56.dp).focusFeedback(), shape = ButtonDefaults.shape(PanelShape),
    colors = if (main) ButtonDefaults.colors(containerColor = Accent, contentColor = OnAccent, focusedContainerColor = Accent, focusedContentColor = OnAccent, pressedContainerColor = Accent, pressedContentColor = OnAccent)
    else ButtonDefaults.colors(containerColor = Panel, contentColor = Ink, focusedContainerColor = Raised, focusedContentColor = Ink, pressedContainerColor = Raised, pressedContentColor = Ink),
    scale = ButtonDefaults.scale(focusedScale = FocusScale),
    border = ButtonDefaults.border(border = if (main) Border.None else Border(BorderStroke(1.dp, Edge), shape = PanelShape), focusedBorder = FocusBorder, pressedBorder = FocusBorder),
    contentPadding = PaddingValues(horizontal = 24.dp),
) {
    Text(label, Modifier.fillMaxHeight().wrapContentHeight(), style = MaterialTheme.typography.titleMedium)
    if (figure != null) Text(figure, Modifier.padding(start = 16.dp).fillMaxHeight().wrapContentHeight(), style = MaterialTheme.typography.titleMedium, fontFamily = NumberFont)
}

@Composable
internal fun TvTab(label: String, isOpen: Boolean, onClick: () -> Unit) = Button(
    onClick = onClick, modifier = Modifier.height(48.dp).semantics { selected = isOpen }.focusFeedback(), shape = ButtonDefaults.shape(PanelShape),
    colors = ButtonDefaults.colors(
        containerColor = Color.Transparent, contentColor = if (isOpen) Accent else Muted, focusedContainerColor = Raised, focusedContentColor = if (isOpen) Accent else Ink,
        pressedContainerColor = Raised, pressedContentColor = Ink,
    ),
    scale = ButtonDefaults.scale(focusedScale = FocusScale), border = ButtonDefaults.border(focusedBorder = FocusBorder, pressedBorder = FocusBorder),
    contentPadding = PaddingValues(horizontal = 16.dp),
) {
    Column(Modifier.fillMaxHeight().wrapContentHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Box(Modifier.width(24.dp).height(3.dp).background(if (isOpen) Accent else Color.Transparent))
    }
}
