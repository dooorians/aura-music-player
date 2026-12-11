package com.ikko.aura.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The header's title, "Accueil" turning into "Bibliothèque" letter by letter as the pages are swiped (the brief's §8, a
 * port of its prototype). Each letter of one word becomes a letter of the other in the same place; the shapes on the way
 * are the interpolation of the two glyphs' signed distance fields; each place's width is interpolated too, so the word
 * grows without one letter running over another. All lengths are design px (the 1080-wide board) unless said otherwise.
 */

private const val TRACKING_EM = -0.03f

private const val SOFT = 1.2f
private const val BS = 4f
private const val R = 3
private const val SPREAD = 36f

private fun titlePaint(typeface: Typeface, sizePx: Float, tracking: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.typeface = typeface
    textSize = sizePx
    fontVariationSettings = "'wght' 800"
    if (tracking) letterSpacing = TRACKING_EM
    color = android.graphics.Color.WHITE
}

private fun encode(d: Float): Int = ((d / SPREAD).coerceIn(-1f, 1f) * 0.5f + 0.5f).let { (it * 255f).roundToInt() }

