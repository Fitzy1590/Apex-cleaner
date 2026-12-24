package com.fitzy.apexcleaner.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.geometry.Offset

// The same shapes as the launcher icon (ic_launcher_foreground), on its 100 by 104 grid. Shield sides run from the bottom up.
private const val LEFT = "M43,89 C31,82 18,70 18,54 V30 L42,20"
private const val RIGHT = "M57,89 C69,82 82,70 82,54 V30 L58,20"
private const val BOLT = "M57,4 L33,56 H48 L41,100 L71,44 H55 Z"
private fun path(d: String): Path = PathParser().parsePathString(d).toPath()
private val LeftPath by lazy { path(LEFT) }
private val RightPath by lazy { path(RIGHT) }
private val BoltPath by lazy { path(BOLT) }

/** Green when fine, amber when low, red when nearly out. */
fun levelColor(freePct: Int, good: Color = Accent): Color = when { freePct < 15 -> Bad; freePct < 30 -> Warn; else -> good }

/**
 * The app icon as a gauge. Each part fills from the bottom: left side [leftPct], right side [rightPct], bolt [boltPct].
 * Decorative: callers print the same figures as text next to it.
 */
@Composable
fun Crest(
    leftPct: Int, rightPct: Int, boltPct: Int, modifier: Modifier = Modifier,
    leftColor: Color = levelColor(leftPct), rightColor: Color = levelColor(rightPct), boltColor: Color = levelColor(boltPct, Bolt),
) = Canvas(modifier.aspectRatio(78f / 100f)) {
    val s = size.width / 78f
    scale(s, s, Offset.Zero) {
        translate(-11f, -2f) {
            side(LeftPath, leftPct, leftColor)
            side(RightPath, rightPct, rightColor)
            drawPath(BoltPath, Track)
            val top = 100f - 96f * boltPct.coerceIn(0, 100) / 100f
            clipRect(left = 0f, top = top, right = 100f, bottom = 104f) { drawPath(BoltPath, boltColor) }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.side(full: Path, pct: Int, color: Color) {
    drawPath(full, Track, style = Stroke(7f, cap = StrokeCap.Round))
    if (pct <= 0) return
    val m = PathMeasure().apply { setPath(full, false) }
    val part = Path()
    m.getSegment(0f, m.length * pct.coerceIn(0, 100) / 100f, part, true)
    drawPath(part, color, style = Stroke(7f, cap = StrokeCap.Round))
}
