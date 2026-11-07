package com.ikko.aura.player.smart

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * What lets the Automix mix a song from a source as it mixes a file of the device.
 *
 * The analysis (tempo, beats, where the song ends, where the next may come in) reads audio, and [TrackAnalyzer] reads files: a song streamed from
 * a source had none, so its pair was never measured and every transition into or out of it was the plain fade of the fallback, which is what "the
 * Automix does not work on online songs" was. This fetches the song's audio once, through the same cache the player reads from (so the song
 * is then already on disk when it plays), keeps one copy in a small folder of the cache directory, and hands that file to the analyzer. The copy is
 * only a working file: the folder keeps the last few and the system may empty it, and the result of the analysis is what persists.
 */
@UnstableApi
class OnlineAnalysisFetcher(
    private val context: Context,
    private val scope: CoroutineScope,
    private val openSource: () -> DataSource,
    private val enabled: suspend () -> Boolean,
    private val analyzer: TrackAnalyzer,
) {
    private val files = ConcurrentHashMap<String, Uri>()
    private val started = ConcurrentHashMap.newKeySet<String>()
    private val failures = ConcurrentHashMap<String, Int>()

    /** Asked on every tick of the crossfade watcher, like [TrackAnalyzer.request]: cheap once a song is fetched, tried or given up. */
    fun request(item: MediaItem, durationMs: Long) {
        val id = item.mediaId
        if (id.isBlank()) return
        files[id]?.let { analyzer.request(id, it, durationMs / 1000.0); return }
        if ((failures[id] ?: 0) >= MAX_FAILURES) return
        val uri = item.localConfiguration?.uri ?: return
        if (!started.add(id)) return
        scope.launch(Dispatchers.IO) {
            try {
                // Measured in an earlier session: nothing to fetch.
                if (analyzer.restoreBlocking(id)) return@launch
                if (!enabled()) return@launch
                val dir = File(context.cacheDir, FOLDER).apply { mkdirs() }
                val file = File(dir, id.replace(UNSAFE, "_") + ".bin")
                if (!file.exists() || file.length() == 0L) download(uri, file)
                prune(dir, file)
                files[id] = Uri.fromFile(file)
            } catch (error: Throwable) {
                failures.merge(id, 1, Int::plus)
                Log.w(TAG, "Could not fetch $id for the analysis: ${error.message}")
            } finally {
                started.remove(id)
            }
        }
    }

    private fun download(uri: Uri, target: File) {
        val part = File(target.parentFile, target.name + ".part")
        val source = openSource()
        try {
            source.open(DataSpec(uri))
            part.outputStream().use { out ->
                val buffer = ByteArray(BUFFER)
                var total = 0L
                while (true) {
                    val read = source.read(buffer, 0, buffer.size)
                    if (read == C.RESULT_END_OF_INPUT) break
                    out.write(buffer, 0, read)
                    total += read
                    // A stream with no end is not a song: stopped rather than filling the cache directory.
                    if (total > MAX_BYTES) throw java.io.IOException("larger than $MAX_BYTES bytes")
                }
            }
            if (!part.renameTo(target)) throw java.io.IOException("could not keep the copy")
        } catch (error: Throwable) {
            part.delete()
            throw error
        } finally {
            runCatching { source.close() }
        }
    }

    /** Keeps the newest few copies beside [keep]: they are working files, not downloads. */
    private fun prune(dir: File, keep: File) {
        val old = dir.listFiles { f -> f != keep && f.name.endsWith(".bin") }?.sortedByDescending { it.lastModified() }.orEmpty()
        old.drop(KEPT).forEach { it.delete() }
        dir.listFiles { f -> f.name.endsWith(".part") }?.filter { System.currentTimeMillis() - it.lastModified() > STALE_PART_MS }?.forEach { it.delete() }
    }

    private companion object {
        const val TAG = "AuraAnalysisFetch"
        const val FOLDER = "automix_online"
        const val BUFFER = 64 * 1024
        const val MAX_BYTES = 48L * 1024 * 1024
        const val KEPT = 6
        const val MAX_FAILURES = 2
        const val STALE_PART_MS = 10 * 60_000L
        val UNSAFE = Regex("[^A-Za-z0-9._-]")
    }
}
