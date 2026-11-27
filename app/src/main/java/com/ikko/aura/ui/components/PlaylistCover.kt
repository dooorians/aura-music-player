package com.ikko.aura.ui.components

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.PlaylistSummary
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val playlistCustomArtCache = LruCache<String, Bitmap>(8).also { cache ->
    com.ikko.aura.util.MemoryTrim.register(onPressure = { cache.evictAll() })
}

/** In-memory cache of downsampled mix cover bitmaps to avoid decoding 1600x1600 images synchronously on UI thread. */
object MixCoverCache {
    private val images = java.util.concurrent.ConcurrentHashMap<Int, androidx.compose.ui.graphics.ImageBitmap>()

    fun get(context: android.content.Context, resId: Int): androidx.compose.ui.graphics.ImageBitmap? {
        val cached = images[resId]
        if (cached != null) return cached
        return runCatching {
            val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 3 }
            android.graphics.BitmapFactory.decodeResource(context.resources, resId, options)?.asImageBitmap()
        }.getOrNull()?.also { images[resId] = it }
    }
}

/**
 * The mixes' covers as their own page draws them (a bitmap at half the file's size, which its palette is read from): decoded once, after the
 * first frame (see MainActivity), instead of in the frame that opens the page, where the decode took about 60 ms of the main thread.
 * A page opened before that has its cover decoded on the spot, as it always was.
 */
object MixPageArtCache {
    private val bitmaps = java.util.concurrent.ConcurrentHashMap<Int, Bitmap>()

    fun peek(resId: Int): Bitmap? = bitmaps[resId]

    fun get(context: android.content.Context, resId: Int): Bitmap? {
        bitmaps[resId]?.let { return it }
        val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
        val decoded = android.graphics.BitmapFactory.decodeResource(context.resources, resId, options) ?: return null
        return bitmaps.putIfAbsent(resId, decoded) ?: decoded
    }
}

/**
 * Loads and displays a custom image chosen by the user for a personal playlist.
 */
@Composable
fun CustomPlaylistArt(uriString: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = playlistCustomArtCache.get(uriString), key1 = uriString) {
        val cached = playlistCustomArtCache.get(uriString)
        if (cached != null) {
            value = cached
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(uriString)
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > 512) {
                        val scale = 512f / longest
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1),
                        )
                    }
                }.also { playlistCustomArtCache.put(uriString, it) }
            }.getOrNull()
        }
    }

    val folderTracker = LocalFolderLayerTracker.current
    if (folderTracker != null) {
        remember(bitmap) {
            folderTracker.markDirty()
            true
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = remember(bitmap) { bitmap!!.asImageBitmap() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.fillMaxSize(),
        )
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.26f)),
            contentAlignment = Alignment.Center,
        ) {
            val u = designUnit()
            Icon(CupertinoIcons.PlaylistMusic, null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(u * 96f))
        }
    }
}

/**
 * Renders the square cover of a playlist:
 * 1. User custom photo if set.
 * 2. Modern mix artwork (WebP cover) if it's a recognized mix category.
 * 3. 2x2 album art mosaic if the playlist has 4+ distinct albums, or 1x1 full cover if 1-3.
 * 4. Sober gray placeholder if empty or no artwork available.
 */
@Composable
fun PlaylistSquareCover(
    playlist: PlaylistSummary,
    tracksById: Map<String, Track>,
    customArtworkUri: String?,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
) {
    val u = designUnit()

    if (!customArtworkUri.isNullOrBlank()) {
        CustomPlaylistArt(uriString = customArtworkUri, modifier = modifier)
        return
    }

    val mixCoverResId = remember(playlist.id, playlist.name) {
        mixCoverForPlaylist(playlist.id, playlist.name)
    }
    if (mixCoverResId != null) {
        val context = LocalContext.current
        val imageBitmap = remember(mixCoverResId) { MixCoverCache.get(context, mixCoverResId) }
        val folderTracker = LocalFolderLayerTracker.current
        if (folderTracker != null) {
            remember(imageBitmap) {
                folderTracker.markDirty()
                true
            }
        }
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = playlist.name,
                contentScale = ContentScale.Crop,
                modifier = modifier.fillMaxSize(),
            )
        } else {
            Image(
                painter = androidx.compose.ui.res.painterResource(mixCoverResId),
                contentDescription = playlist.name,
                contentScale = ContentScale.Crop,
                modifier = modifier.fillMaxSize(),
            )
        }
        return
    }

    val mixArtwork = remember(playlist.id, playlist.name) {
        mixArtworkForPlaylist(playlist.id, playlist.name)
    }
    if (mixArtwork != null) {
        MixArtworkView(artwork = mixArtwork, modifier = modifier.fillMaxSize(), playing = playing)
        return
    }

    if (playlist.trackCount > 0) {
        val effectiveUris = remember(playlist.coverUris, playlist.trackIds, tracksById) {
            if (playlist.coverUris.isNotEmpty()) playlist.coverUris
            else {
                val seen = mutableSetOf<String>()
                playlist.trackIds.mapNotNull { tracksById[it]?.artworkUri?.toString() }.filter { seen.add(it) }.take(4)
            }
        }

        when {
            effectiveUris.size >= 4 -> {
                // 2x2 mosaic
                val zeroShape = RoundedCornerShape(0.dp)
                val u0 = remember(effectiveUris[0]) { Uri.parse(effectiveUris[0]) }
                val u1 = remember(effectiveUris[1]) { Uri.parse(effectiveUris[1]) }
                val u2 = remember(effectiveUris[2]) { Uri.parse(effectiveUris[2]) }
                val u3 = remember(effectiveUris[3]) { Uri.parse(effectiveUris[3]) }
                Column(modifier = modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                uri = u0,
                                contentDescription = null,
                                shape = zeroShape,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = 48.dp,
                                cacheKey = effectiveUris[0],
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                uri = u1,
                                contentDescription = null,
                                shape = zeroShape,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = 48.dp,
                                cacheKey = effectiveUris[1],
                            )
                        }
                    }
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                uri = u2,
                                contentDescription = null,
                                shape = zeroShape,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = 48.dp,
                                cacheKey = effectiveUris[2],
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                uri = u3,
                                contentDescription = null,
                                shape = zeroShape,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = 48.dp,
                                cacheKey = effectiveUris[3],
                            )
                        }
                    }
                }
                return
            }
            effectiveUris.isNotEmpty() -> {
                // Single full cover
                val u0 = remember(effectiveUris[0]) { Uri.parse(effectiveUris[0]) }
                AlbumArt(
                    uri = u0,
                    contentDescription = null,
                    shape = RoundedCornerShape(0.dp),
                    modifier = modifier.fillMaxSize(),
                    targetSizeDp = 120.dp,
                    cacheKey = effectiveUris[0],
                )
                return
            }
        }
    }

    // A playlist the app makes (the recommended ones) with no song cover to show (a profile that was reset, songs of a source that are not in
    // the library): its own colours, as the others of its kind have, not the grey tile.
    val lower = playlist.name.trim().lowercase()
    val ambience = when {
        lower.contains("nouveaut") || lower.contains("style") || lower.contains("du jour") -> com.ikko.aura.data.home.CardAmbience.NOUVEAUTES
        else -> null
    }
    if (ambience != null) {
        val art = com.ikko.aura.ui.screens.home.rememberMixArt(ambience, emptyList())
        val folderTracker = LocalFolderLayerTracker.current
        if (folderTracker != null) {
            remember(art) {
                folderTracker.markDirty()
                true
            }
        }
        if (art != null) {
            Image(bitmap = remember(art) { art.asImageBitmap() }, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.fillMaxSize())
            return
        }
    }

    // Sober empty state: gray tile with icon
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.26f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            CupertinoIcons.PlaylistMusic,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.45f),
            modifier = Modifier.size(u * 96f),
        )
    }
}
