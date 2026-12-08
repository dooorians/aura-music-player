package com.ikko.aura.ui.screens.nowplaying

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow

/**
 * The disc under the player's star and ⋯ (BitChord's vibrant chrome): it lightens what is behind it, and over a pale ground, where a white
 * glyph on a lightened white could not be read, it darkens it instead. The ground picture carries its own light (see [GroundPicture.lumaAt],
 * read when it is baked, off the main thread), so the disc changes in the very frame the ground does.
 * [discAlpha]: the disc's strength (more when the button is on).
 */
@Composable
internal fun Modifier.playerChromeDisc(discAlpha: () -> Float): Modifier {
    val ground = LocalGroundPicture.current
    val centre = remember { arrayOf(Offset.Unspecified) }
    return this
        .onGloballyPositioned { c -> centre[0] = c.positionInWindow() + Offset(c.size.width / 2f, c.size.height / 2f) }
        .drawBehind {
            val a = discAlpha()
            val at = centre[0]
            val light = at != Offset.Unspecified && (ground?.value?.lumaAt(at.x, at.y) ?: 0f) > CHROME_LIGHT_FROM
            if (light) {
                // A pale ground: a shade under the white glyph, deeper when it is on, as the dodge is brighter.
                drawCircle(color = Color.Black.copy(alpha = a + .08f))
            } else {
                // BitChord vibrant chrome: 2.5x ColorDodge over the album backdrop + 0.12 Plus floor so it never vanishes on pure black.
                val inkAlpha = (a * 2.5f).coerceAtMost(1f)
                val ink = Color(0xFF999999)
                drawCircle(color = ink.copy(alpha = inkAlpha * 0.12f), blendMode = BlendMode.Plus)
                drawCircle(color = ink.copy(alpha = inkAlpha), blendMode = BlendMode.ColorDodge)
            }
        }
}

/** Over a ground this light (0..1) a lightened disc is white on white: it darkens instead. */
internal const val CHROME_LIGHT_FROM = .55f

/** The side, in pixels of the baked picture, of a cell of its light grid. */
internal const val GROUND_LUMA_CELL = 12

/** The mean light of each [cell]-square cell of an ARGB picture [w]×[h], row by row. */
internal fun groundLumaGrid(pixels: IntArray, w: Int, h: Int, cell: Int): FloatArray {
    val gw = (w + cell - 1) / cell
    val gh = (h + cell - 1) / cell
    val sum = DoubleArray(gw * gh)
    val n = IntArray(gw * gh)
    for (y in 0 until h) for (x in 0 until w) {
        val px = pixels[y * w + x]
        val i = (y / cell) * gw + x / cell
        sum[i] += (0.2126 * ((px ushr 16) and 0xFF) + 0.7152 * ((px ushr 8) and 0xFF) + 0.0722 * (px and 0xFF)) / 255.0
        n[i]++
    }
    return FloatArray(gw * gh) { (sum[it] / n[it].coerceAtLeast(1)).toFloat() }
}
