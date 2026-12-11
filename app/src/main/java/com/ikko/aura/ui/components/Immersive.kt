package com.ikko.aura.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import kotlin.random.Random

/**
 * The "F" backgrounds of the Claude Design project: a base colour and six large soft blobs of colour (blurred by 120 px of
 * the 1080-px design), a grain over them in Overlay at 14 %, and a dark fall-off over the bottom of the screen. One
 * [ImmersivePalette] per mood or per cover. The design is the phone's own size (1080 x 1240 px), so its pixels are
 * laid out directly: see [designUnit].
 */
@Stable
class ImmersivePalette(val base: Color, val blobs: List<Color>) {
    override fun equals(other: Any?) = other is ImmersivePalette && other.base == base && other.blobs == blobs
    override fun hashCode() = base.hashCode() * 31 + blobs.hashCode()
}

private fun c(hex: Long) = Color(0xFF000000 or hex)
private fun p(base: Long, vararg blobs: Long) = ImmersivePalette(c(base), blobs.map { c(it) })

/**
 * A palette made from a cover's hue, in the proportions of the drawn ones: [dark] for the library (the brown of FTitres:
 * a deep base, two light patches) and not for an album's page (the violet of FAlbum: a mid base, light and deep patches).
 * [hue] null is a cover with no colour: a grey-blue.
 */
fun immersiveFromCover(hue: Float?, saturation: Float, dark: Boolean): ImmersivePalette {
    val h = hue ?: 235f
    val s = if (hue == null) 0.12f else saturation.coerceIn(0.35f, 0.85f)
    fun col(dh: Float, sat: Float, l: Float) = Color(ColorUtils.HSLToColor(floatArrayOf((h + dh + 360f) % 360f, (s * sat).coerceIn(0f, 1f), l)))
    return if (dark) {
        ImmersivePalette(
            base = col(0f, 1f, 0.18f),
            blobs = listOf(col(0f, 1f, 0.54f), col(0f, 1f, 0.33f), col(0f, 1f, 0.07f), col(4f, 1.1f, 0.44f), col(0f, 1f, 0.04f), col(-4f, 1f, 0.26f)),
        )
    } else {
        ImmersivePalette(
            base = col(0f, 1f, 0.5f),
            blobs = listOf(col(0f, 1f, 0.74f), col(-12f, 1f, 0.23f), col(8f, 1f, 0.62f), col(35f, 0.9f, 0.67f), col(-8f, 1f, 0.37f), col(-25f, 1f, 0.58f)),
        )
    }
}

/** One design pixel, in dp: the design is 1080 px wide and the phone's width is that. Provided once in [com.ikko.aura.ui.theme.AuraTheme]. */
val LocalDesignUnit = androidx.compose.runtime.staticCompositionLocalOf { 0.4.dp }

@Composable
fun designUnit(): Dp = LocalDesignUnit.current

private val grainBitmap: Bitmap by lazy {
    val rnd = Random(3)
    val px = IntArray(128 * 128) { val v = rnd.nextInt(256); (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
    Bitmap.createBitmap(px, 128, 128, Bitmap.Config.ARGB_8888)
}

/** A cover's own colour (hue, saturation), for [immersiveFromCover]. */
fun hueAndSaturation(color: Color): Pair<Float, Float> {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), hsl)
    return hsl[0] to hsl[1]
}

/** A size of the design in px, as text size (the screen's width is the design's, so this does not follow the font scale). */
@Composable
fun designSp(px: Float): androidx.compose.ui.unit.TextUnit {
    val d = androidx.compose.ui.platform.LocalDensity.current
    return with(d) { (designUnit() * px).toSp() }
}
