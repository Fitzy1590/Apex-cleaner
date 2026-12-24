package com.fitzy.apexcleaner.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/** Obsidian panel with a thin edge: one container for a group of related rows. */
@Composable
fun ApexCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(
    modifier, colors = CardDefaults.cardColors(containerColor = Panel, contentColor = Ink), border = BorderStroke(1.dp, Edge), content = content,
)

private val ToolPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

/** Safe Clean only: the one bright button on the screen. */
@Composable
fun MainButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    Button(onClick, modifier.heightIn(min = 56.dp), enabled, shape = MaterialTheme.shapes.medium, contentPadding = ToolPadding, content = content)

/** The action inside a tool card, and the picked choice in a row of choices. */
@Composable
fun ToolButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(containerColor = AccentDim, contentColor = Accent, disabledContainerColor = Raised, disabledContentColor = Muted),
    content: @Composable RowScope.() -> Unit,
) = Button(onClick, modifier.heightIn(min = 48.dp), enabled, shape = MaterialTheme.shapes.medium, colors = colors, contentPadding = ToolPadding, content = content)

/** Everything secondary. */
@Composable
fun QuietButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) = OutlinedButton(
    onClick, modifier.heightIn(min = 48.dp), enabled, shape = MaterialTheme.shapes.medium,
    colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink, disabledContentColor = Muted),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), contentPadding = ToolPadding, content = content,
)

/** Shows [short] with "More"; a tap opens [full], so no explanation or safety note is lost. */
@Composable
fun Blurb(full: String, short: String = full.substringBefore(". ").trimEnd('.') + ".") {
    if (full.length <= short.length) { Text(full, style = MaterialTheme.typography.bodySmall); return }
    var open by rememberSaveable { mutableStateOf(false) }
    // Compose widens a small tap area to 48dp by itself, so the text needs no padding for touch.
    Text(
        buildAnnotatedString {
            append(if (open) full else short)
            append(" ")
            withStyle(SpanStyle(color = Bolt, fontWeight = FontWeight.SemiBold)) { append(if (open) "Less" else "More") }
        },
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.fillMaxWidth()
            .clickable(onClickLabel = if (open) "Hide the full explanation" else "Show the full explanation", role = Role.Button) { open = !open },
    )
}
