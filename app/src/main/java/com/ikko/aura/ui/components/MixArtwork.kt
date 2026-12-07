package com.ikko.aura.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ikko.aura.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The animated artwork of a mix: three grainy mesh keyframes ([frameA], [frameB], [frameC]) that
 * crossfade continuously in a smooth GPU loop with subtle organic breathing motion — zero video
 * decoders, zero TextureView overhead, and instant resume across screen transitions.
 */
@Immutable
class MixArtwork(
    @param:DrawableRes val frameA: Int,
    @param:DrawableRes val frameB: Int,
    @param:DrawableRes val frameC: Int,
) {
    /** First keyframe, used as static poster and colour extraction source. */
    @get:DrawableRes val poster: Int get() = frameA
}

/** The animated artwork of the mix with this card id, covering all 8 Wisp mix categories. */
fun mixArtworkOf(id: String?): MixArtwork? = when (id) {
    "fav" -> MixArtwork(R.drawable.mix_frame_fav_a, R.drawable.mix_frame_fav_b, R.drawable.mix_frame_fav_c)
    "disc" -> MixArtwork(R.drawable.mix_frame_disc_a, R.drawable.mix_frame_disc_b, R.drawable.mix_frame_disc_c)
    "chill" -> MixArtwork(R.drawable.mix_frame_chill_a, R.drawable.mix_frame_chill_b, R.drawable.mix_frame_chill_c)
    "night" -> MixArtwork(R.drawable.mix_frame_night_a, R.drawable.mix_frame_night_b, R.drawable.mix_frame_night_c)
    "energy" -> MixArtwork(R.drawable.mix_frame_energy_a, R.drawable.mix_frame_energy_b, R.drawable.mix_frame_energy_c)
    "daily" -> MixArtwork(R.drawable.mix_frame_daily_a, R.drawable.mix_frame_daily_b, R.drawable.mix_frame_daily_c)
    "new" -> MixArtwork(R.drawable.mix_frame_new_a, R.drawable.mix_frame_new_b, R.drawable.mix_frame_new_c)
    "style" -> MixArtwork(R.drawable.mix_frame_style_a, R.drawable.mix_frame_style_b, R.drawable.mix_frame_style_c)
    else -> null
}

/** The modern WebP cover drawable resource for each mix category id. */
@DrawableRes
fun mixCoverRes(id: String?): Int? = when (id) {
    "style" -> R.drawable.mix_cover_style
    "disc" -> R.drawable.mix_cover_disc
    "energy" -> R.drawable.mix_cover_energy
    "fav" -> R.drawable.mix_cover_fav
    "daily" -> R.drawable.mix_cover_daily
    "new" -> R.drawable.mix_cover_new
    "night" -> R.drawable.mix_cover_night
    "chill" -> R.drawable.mix_cover_chill
    else -> null
}

/**
 * Returns the modern WebP mix cover drawable for a playlist if it matches one of the mix categories.
 */
@DrawableRes
fun mixCoverForPlaylist(id: Long, name: String, autoKey: String? = null): Int? {
    if (autoKey != null) {
        mixCoverRes(autoKey)?.let { return it }
    }
    if (id == -2L) return mixCoverRes("fav")
    val lower = name.trim().lowercase()
    return when {
        lower.contains("favori") || lower.contains("préféré") || lower.contains("prefere") -> mixCoverRes("fav")
        lower.contains("nouveaut") || lower.contains("nouveau") || lower.contains("new") -> mixCoverRes("new")
        lower.contains("du jour") || lower.contains("quotidien") || lower.contains("daily") -> mixCoverRes("daily")
        lower.contains("découverte") || lower.contains("decouverte") || lower.contains("discovery") || lower.contains("disc") -> mixCoverRes("disc")
        lower.contains("bouge") || lower.contains("énerg") || lower.contains("energ") -> mixCoverRes("energy")
        lower.contains("chill") || lower.contains("détente") || lower.contains("detente") -> mixCoverRes("chill")
        lower.contains("nuit") || lower.contains("night") -> mixCoverRes("night")
        lower.contains("style") || lower.contains("genre") -> mixCoverRes("style")
        else -> null
    }
}

/**
 * Returns the animated mix artwork for a playlist if it matches one of the 8 categories (by autoKey, id or name).
 */
fun mixArtworkForPlaylist(id: Long, name: String, autoKey: String? = null): MixArtwork? {
    if (autoKey != null) {
        mixArtworkOf(autoKey)?.let { return it }
    }
    if (id == -2L) return mixArtworkOf("fav")
    val lower = name.trim().lowercase()
    return when {
        lower.contains("favori") || lower.contains("préféré") || lower.contains("prefere") -> mixArtworkOf("fav")
        lower.contains("nouveaut") || lower.contains("nouveau") || lower.contains("new") -> mixArtworkOf("new")
        lower.contains("du jour") || lower.contains("quotidien") || lower.contains("daily") -> mixArtworkOf("daily")
        lower.contains("découverte") || lower.contains("decouverte") || lower.contains("discovery") || lower.contains("disc") -> mixArtworkOf("disc")
        lower.contains("bouge") || lower.contains("énerg") || lower.contains("energ") -> mixArtworkOf("energy")
        lower.contains("chill") || lower.contains("détente") || lower.contains("detente") -> mixArtworkOf("chill")
        lower.contains("nuit") || lower.contains("night") -> mixArtworkOf("night")
        lower.contains("style") || lower.contains("genre") -> mixArtworkOf("style")
        else -> null
    }
}

/** Duration in seconds for one full A -> B -> C -> A cycle (3.5 s per morph phase). */
private const val CYCLE_SECONDS = 10.5f

/** Shared process-lifetime cache of decoded 640x640 WebP keyframes so scroll/swipe never re-decodes. */
private object MixFrameCache {
    private val cache = ConcurrentHashMap<Int, ImageBitmap>()

    fun peek(@DrawableRes resId: Int): ImageBitmap? = cache[resId]

    suspend fun get(context: Context, @DrawableRes resId: Int): ImageBitmap? {
        cache[resId]?.let { return it }
        return withContext(Dispatchers.Default) {
            cache[resId] ?: runCatching {
                val bmp = BitmapFactory.decodeResource(context.resources, resId) ?: return@runCatching null
                bmp.prepareToDraw()
                bmp.asImageBitmap().also { cache[resId] = it }
            }.getOrNull()
        }
    }
}

/**
 * Pure GPU-rendered animated mix artwork: smoothly morphs between [MixArtwork.frameA],
 * [MixArtwork.frameB], and [MixArtwork.frameC] with gentle organic breathing motion.
 * Pauses seamlessly in place when [playing] is false or the app is backgrounded, and resumes
 * from the exact same phase with zero flicker or hardware decoder overhead.
 */
@Composable
fun MixArtworkView(artwork: MixArtwork, modifier: Modifier = Modifier, playing: Boolean = true) {
    val context = LocalContext.current
    var host: Context = context
    while (host is android.content.ContextWrapper && host !is androidx.lifecycle.LifecycleOwner) host = host.baseContext
    val lifecycle = ((host as? androidx.lifecycle.LifecycleOwner) ?: LocalLifecycleOwner.current).lifecycle
    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val frames by produceState<List<ImageBitmap>?>(
        initialValue = run {
            val a = MixFrameCache.peek(artwork.frameA)
            val b = MixFrameCache.peek(artwork.frameB)
            val c = MixFrameCache.peek(artwork.frameC)
            if (a != null && b != null && c != null) listOf(a, b, c) else null
        },
        key1 = artwork.frameA,
        key2 = artwork.frameB,
        key3 = artwork.frameC,
    ) {
        val appCtx = context.applicationContext
        val a = MixFrameCache.get(appCtx, artwork.frameA)
        val b = MixFrameCache.get(appCtx, artwork.frameB)
        val c = MixFrameCache.get(appCtx, artwork.frameC)
        if (a != null && b != null && c != null) {
            value = listOf(a, b, c)
        }
    }

    // Offset initial phase per artwork so two neighbouring Mix cards on Home never pulse in lockstep.
    val initialPhase = remember(artwork.frameA) { ((artwork.frameA * 2654435761L ushr 16) % 1000L) / 1000f * CYCLE_SECONDS }
    val clockSeconds = remember(artwork.frameA) { mutableFloatStateOf(initialPhase) }
    val shouldAnimate = playing && resumed && frames != null

    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNs != 0L) {
                    val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    clockSeconds.floatValue += dt
                }
                lastNs = now
            }
        }
    }

    Box(modifier.clipToBounds()) {
        Canvas(Modifier.fillMaxSize()) {
            val list = frames ?: return@Canvas
            val t = clockSeconds.floatValue
            val phase = ((t % CYCLE_SECONDS) / CYCLE_SECONDS) * 3f
            val idx0 = phase.toInt().coerceIn(0, 2)
            val idx1 = (idx0 + 1) % 3
            val frac = phase - idx0
            // Cosine ease-in-out for silk-smooth transitions between the 3 mesh keyframes.
            val blend = (0.5f - 0.5f * cos(frac * PI)).toFloat()

            // Subtle organic breathing zoom (1.06x..1.12x) and gentle drift so the grainy mesh feels alive.
            val zoom = 1.09f + 0.03f * sin(t * 0.42f).toFloat()
            val panX = size.width * 0.028f * sin(t * 0.31f).toFloat()
            val panY = size.height * 0.028f * cos(t * 0.27f).toFloat()

            withTransform({
                translate(left = panX, top = panY)
                scale(scaleX = zoom, scaleY = zoom, pivot = center)
            }) {
                drawCroppedFrame(list[idx0], alpha = 1f)
                if (blend > 0.002f) {
                    drawCroppedFrame(list[idx1], alpha = blend)
                }
            }
        }
    }
}

private fun DrawScope.drawCroppedFrame(image: ImageBitmap, alpha: Float) {
    val vw = size.width
    val vh = size.height
    if (vw <= 0f || vh <= 0f) return
    val iw = image.width.toFloat()
    val ih = image.height.toFloat()
    val scale = maxOf(vw / iw, vh / ih)
    val dstW = (iw * scale).roundToInt().coerceAtLeast(1)
    val dstH = (ih * scale).roundToInt().coerceAtLeast(1)
    val left = ((vw - dstW) * 0.5f).roundToInt()
    val top = ((vh - dstH) * 0.5f).roundToInt()
    drawImage(
        image = image,
        dstOffset = IntOffset(left, top),
        dstSize = IntSize(dstW, dstH),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}
