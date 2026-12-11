package com.ikko.aura.ui.screens.home

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import com.ikko.aura.ui.components.pressScale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ikko.aura.data.home.CardAmbience
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.viewmodel.ForYouCard
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** A blurred patch of colour: where it sits (% of the card), its size (× the card's width), opacity, stretch and turn. */
private class Blob(val color: Color, val x: Float, val y: Float, val size: Float, val alpha: Float, val stretch: Float, val rot: Float)

/** The light fold: colour, opacity, angle, vertical position (%), width and height (× the card's width), light edge. */
private class Sheen(val color: Color, val alpha: Float, val angle: Float, val y: Float, val w: Float, val h: Float, val edge: Float, val blur: Float)

private class Look(val base0: Color, val base1: Color, val angle: Float, val blobs: List<Blob>, val sheen: Sheen)

private fun c(hex: Long) = Color(0xFF000000 or hex)

/** The six moods, from the design: two deep tones of one hue, four patches around them, one fold of light. */
private val Looks: Map<CardAmbience, Look> = mapOf(
    CardAmbience.FAVORIS to Look(c(0x4f17d6), c(0x8b3cf2), 160f, listOf(
        Blob(c(0x3510c4), 12f, 18f, 1.15f, 1f, 1.0f, 0f), Blob(c(0xff8db6), 88f, 32f, 1.0f, .95f, 1.35f, 30f),
        Blob(c(0xffb9a6), 74f, 88f, .95f, .9f, 1.1f, -20f), Blob(c(0xa63ef6), 18f, 86f, 1.0f, 1f, 1.0f, 0f)),
        Sheen(c(0xffd3e6), .55f, -36f, 26f, 1.6f, .56f, 180f, 0.035f)),
    CardAmbience.DECOUVERTE to Look(c(0x0b2cb4), c(0x2b5ef0), 200f, listOf(
        Blob(c(0x1cc8d8), 14f, 90f, 1.2f, .95f, 1.5f, 15f), Blob(c(0x081c8c), 90f, 14f, 1.1f, 1f, 1.2f, -35f),
        Blob(c(0x7090ff), 78f, 70f, .75f, .85f, 1.0f, 0f), Blob(c(0x2848e6), 10f, 20f, .85f, 1f, 1.3f, 50f)),
        Sheen(c(0xb0f2ff), .45f, 22f, 68f, 1.4f, .72f, 0f, 0.045f)),
    CardAmbience.NOUVEAUTES to Look(c(0xdf1d4c), c(0xff5a7e), 130f, listOf(
        Blob(c(0xffe1e8), 46f, 46f, .62f, .9f, 1.6f, -45f), Blob(c(0xc40e3b), 92f, 78f, 1.1f, 1f, 1.0f, 0f),
        Blob(c(0xff90a9), 8f, 12f, .95f, .95f, 1.3f, 25f), Blob(c(0xff2b56), 14f, 96f, .9f, 1f, 1.1f, 0f)),
        Sheen(c(0xffffff), .5f, -64f, 44f, 1.2f, .44f, 180f, 0.03f)),
    CardAmbience.ENERGIE to Look(c(0xe0160b), c(0xff3a14), 180f, listOf(
        Blob(c(0xff8a1f), 42f, 52f, 1.05f, .9f, 1.25f, 10f), Blob(c(0xbd0c07), 6f, 94f, 1.0f, 1f, 1.0f, 0f),
        Blob(c(0xffb547), 96f, 4f, .7f, .95f, 1.7f, -40f), Blob(c(0xff4d1a), 90f, 70f, .9f, 1f, 1.0f, 0f)),
        Sheen(c(0xffd590), .5f, -58f, 10f, 1.3f, .34f, 180f, 0.022f)),
    CardAmbience.CHILL to Look(c(0x05625b), c(0x0b8f80), 140f, listOf(
        Blob(c(0x34e4a6), 50f, 8f, 1.1f, .85f, 1.8f, 0f), Blob(c(0x0a7ea8), 6f, 50f, .95f, 1f, 1.2f, 70f),
        Blob(c(0x033d3c), 60f, 100f, 1.2f, 1f, 1.5f, 0f), Blob(c(0x80f0c5), 94f, 56f, .6f, .8f, 1.0f, 0f)),
        Sheen(c(0xc8fff1), .38f, -4f, 58f, 1.8f, .5f, 0f, 0.05f)),
    CardAmbience.NUIT to Look(c(0x28187a), c(0x4a2fb2), 190f, listOf(
        Blob(c(0x8a6cff), 24f, 30f, 1.0f, .95f, 1.2f, -25f), Blob(c(0x160b4e), 90f, 10f, 1.15f, 1f, 1.0f, 0f),
        Blob(c(0xd18dff), 80f, 84f, .8f, .85f, 1.45f, 35f), Blob(c(0x3c58e6), 8f, 92f, .9f, 1f, 1.0f, 0f)),
        Sheen(c(0xe8daff), .42f, 30f, 36f, 1.5f, .6f, 180f, 0.04f)),
)

private val grainBitmap: Bitmap by lazy {
    val rnd = Random(7)
    val px = IntArray(128 * 128) { val v = rnd.nextInt(256); (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
    Bitmap.createBitmap(px, 128, 128, Bitmap.Config.ARGB_8888)
}

private val Float.em get() = androidx.compose.ui.unit.TextUnit(this, androidx.compose.ui.unit.TextUnitType.Em)

/** The Home card an automatic playlist ([key]: "disc", "top", "style") was opened from. */
fun cardAmbienceOf(key: String): CardAmbience? = when (key) {
    "disc" -> CardAmbience.DECOUVERTE
    "fav" -> CardAmbience.FAVORIS
    "top" -> CardAmbience.ENERGIE
    "style", "new" -> CardAmbience.NOUVEAUTES
    "night" -> CardAmbience.NUIT
    "chill" -> CardAmbience.CHILL
    "energy" -> CardAmbience.ENERGIE
    else -> null
}

private val MixBackgrounds = intArrayOf(
    com.ikko.aura.R.drawable.mix_bg_01, com.ikko.aura.R.drawable.mix_bg_02, com.ikko.aura.R.drawable.mix_bg_03,
    com.ikko.aura.R.drawable.mix_bg_04, com.ikko.aura.R.drawable.mix_bg_05, com.ikko.aura.R.drawable.mix_bg_06,
    com.ikko.aura.R.drawable.mix_bg_07, com.ikko.aura.R.drawable.mix_bg_08, com.ikko.aura.R.drawable.mix_bg_09,
    com.ikko.aura.R.drawable.mix_bg_10, com.ikko.aura.R.drawable.mix_bg_11, com.ikko.aura.R.drawable.mix_bg_12,
    com.ikko.aura.R.drawable.mix_bg_13, com.ikko.aura.R.drawable.mix_bg_14, com.ikko.aura.R.drawable.mix_bg_15,
    com.ikko.aura.R.drawable.mix_bg_16, com.ikko.aura.R.drawable.mix_bg_17, com.ikko.aura.R.drawable.mix_bg_18,
)

/** The plain gradients: one of the 18 under a veil of two random colours (for covers that have no colours to use). */
internal fun mixGradientBitmap(context: android.content.Context, ambience: CardAmbience, day: Long, sizePx: Int): Bitmap {
    val rnd = Random(day * 104729L + ambience.ordinal * 31L + 5)
    val bg = MixBackgrounds[rnd.nextInt(MixBackgrounds.size)]
    // randomColor(): each of the six hex digits drawn on its own, so the colours can be any.
    fun randomColor() = android.graphics.Color.rgb(rnd.nextInt(256) and 0xFF, rnd.nextInt(256), rnd.nextInt(256))
    val angle = Math.toRadians(rnd.nextInt(180).toDouble())
    val c1 = randomColor()
    val c2 = randomColor()
    val veil = 0.1f + rnd.nextFloat() * 0.6f
    val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val src = android.graphics.BitmapFactory.decodeResource(context.resources, bg)
    canvas.drawBitmap(src, null, android.graphics.Rect(0, 0, sizePx, sizePx), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    src.recycle()
    // CSS linear-gradient(angle): along (sin, -cos), its line as long as the square's projection on it.
    val half = (sizePx * (kotlin.math.abs(kotlin.math.sin(angle)) + kotlin.math.abs(kotlin.math.cos(angle)))).toFloat() / 2f
    val mid = sizePx / 2f
    val dx = kotlin.math.sin(angle).toFloat() * half
    val dy = -kotlin.math.cos(angle).toFloat() * half
    canvas.drawRect(
        0f, 0f, sizePx.toFloat(), sizePx.toFloat(),
        android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(mid - dx, mid - dy, mid + dx, mid + dy, c1, c2, Shader.TileMode.CLAMP)
            alpha = (veil * 255f).toInt()
        },
    )
    return out
}
