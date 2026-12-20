package com.zaid.platinumm50remote.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

enum class GlyphKind { POWER, STOP, REPEAT, PREV, NEXT, PLAY_PAUSE }

/** Hand-drawn vector glyphs: no icon-library dependency. */
@Composable
fun Glyph(kind: GlyphKind, color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.minDimension
        when (kind) {
            GlyphKind.POWER -> {
                val sw = w * 0.11f
                drawArc(color, -50f, 280f, false, Offset(w * 0.12f, w * 0.18f), Size(w * 0.76f, w * 0.76f), style = Stroke(sw, cap = StrokeCap.Round))
                drawLine(color, Offset(w / 2, w * 0.05f), Offset(w / 2, w * 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            GlyphKind.STOP -> drawRect(color, Offset(w * 0.2f, w * 0.2f), Size(w * 0.6f, w * 0.6f))
            GlyphKind.PREV -> {
                drawRect(color, Offset(w * 0.1f, w * 0.15f), Size(w * 0.1f, w * 0.7f))
                tri(color, w * 0.85f, w * 0.15f, w * 0.85f, w * 0.85f, w * 0.28f, w * 0.5f)
            }
            GlyphKind.NEXT -> {
                drawRect(color, Offset(w * 0.8f, w * 0.15f), Size(w * 0.1f, w * 0.7f))
                tri(color, w * 0.15f, w * 0.15f, w * 0.15f, w * 0.85f, w * 0.72f, w * 0.5f)
            }
            GlyphKind.PLAY_PAUSE -> {
                tri(color, w * 0.05f, w * 0.15f, w * 0.05f, w * 0.85f, w * 0.55f, w * 0.5f)
                drawRect(color, Offset(w * 0.66f, w * 0.15f), Size(w * 0.11f, w * 0.7f))
                drawRect(color, Offset(w * 0.84f, w * 0.15f), Size(w * 0.11f, w * 0.7f))
            }
            GlyphKind.REPEAT -> {
                val sw = w * 0.1f
                val r = w * 0.34f
                val c = Offset(w / 2, w / 2)
                drawArc(color, -60f, 300f, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(sw, cap = StrokeCap.Round))
                // arrowhead at the arc end (240° measured clockwise from 3 o'clock)
                val a = Math.toRadians(240.0)
                val px = c.x + r * cos(a).toFloat(); val py = c.y + r * sin(a).toFloat()
                val tx = -sin(a).toFloat(); val ty = cos(a).toFloat()
                val nx = cos(a).toFloat(); val ny = sin(a).toFloat()
                tri(color, px + nx * w * 0.16f, py + ny * w * 0.16f, px - nx * w * 0.16f, py - ny * w * 0.16f, px + tx * w * 0.22f, py + ty * w * 0.22f)
            }
        }
    }
}

private fun DrawScope.tri(color: Color, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
    val p = Path().apply { moveTo(x1, y1); lineTo(x2, y2); lineTo(x3, y3); close() }
    drawPath(p, color)
}
