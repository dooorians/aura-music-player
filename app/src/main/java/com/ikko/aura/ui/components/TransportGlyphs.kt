package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform

/** The press halo of a transport glyph: how strong it is at once, and how long it takes to fade after the finger. */
internal const val HALO_ALPHA = 0.16f
internal const val HALO_FADE_MS = 240
internal const val CHASE_MS = 280

/**
 * The skip glyph: two rounded triangles that, as [progress] runs 0→1, move one slot along the direction of travel — a
 * third comes in behind them from the edge and the leading one leaves — shrinking and fading with their distance from
 * the middle, so the pair breathes. At 0 and at 1 the picture is the same: the resting pair.
 */
@Composable
internal fun SkipGlyph(forward: Boolean, color: Color, progress: () -> Float, modifier: Modifier = Modifier) {
    // A single filled rounded-corner triangle path (no separate fill + stroke overlap, zero saveLayer FBOs),
    // so every triangle has a 100% uniform colour even when `color` is translucent.
    androidx.compose.foundation.layout.Spacer(modifier.drawWithCache {
        val h = size.height * 0.62f
        val w = h * 0.90f
        val slot = w * 0.98f
        val r = h * 0.14f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val dir = if (forward) 1f else -1f
        val halfW = w / 2f
        val halfH = h / 2f
        val edgeLen = kotlin.math.hypot(w.toDouble(), halfH.toDouble()).toFloat().coerceAtLeast(1f)
        val ux = w / edgeLen
        val uy = halfH / edgeLen
        val path = androidx.compose.ui.graphics.Path().apply {
            // Start just below top-left corner along the vertical left edge
            moveTo(-halfW, -halfH + r)
            // Top-left rounded corner -> top diagonal edge
            quadraticTo(-halfW, -halfH, -halfW + ux * r, -halfH + uy * r)
            lineTo(halfW - ux * r, -uy * r)
            // Right tip rounded corner -> bottom diagonal edge
            quadraticTo(halfW, 0f, halfW - ux * r, uy * r)
            lineTo(-halfW + ux * r, halfH - uy * r)
            // Bottom-left rounded corner -> back up left edge
            quadraticTo(-halfW, halfH, -halfW, halfH - r)
            close()
        }
        onDrawBehind {
            val t = progress()
            // Slots -1, 0 and 1 (the pair rests on 0 and 1, centred on 0.5), carried by t.
            for (i in -1..1) {
                val x = i + t
                val d = kotlin.math.abs(x - 0.5f)
                val scale = if (d <= 0.5f) 1f else (1f - 0.65f * (d - 0.5f)).coerceIn(0.2f, 1f)
                var alpha = if (d <= 0.5f) 1f else (1f - (d - 0.5f)).coerceIn(0f, 1f)
                if (i == -1) alpha *= (0.55f + 0.45f * t)
                if (alpha <= 0.01f) continue
                val centreX = cx + dir * (x - 0.5f) * slot
                withTransform({
                    translate(centreX, cy)
                    scale(scale * dir, scale, androidx.compose.ui.geometry.Offset.Zero)
                }) {
                    drawPath(path, color.copy(alpha = (color.alpha * alpha).coerceIn(0f, 1f)))
                }
            }
        }
    })
}
