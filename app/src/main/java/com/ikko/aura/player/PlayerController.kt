package com.ikko.aura.player

import com.ikko.aura.player.smart.AutomixSettings
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ikko.aura.data.model.Track
import com.ikko.aura.startup.FirstFrame
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The app's single connection to the [Player] living inside [PlaybackService]. Every command and
 * every bit of state observation anywhere in Aura (the position ticker, the notification, the
 * lock screen) goes through the same [MediaController] here — there is no second, separate
 * `ExoPlayer` reference anywhere else in the process to drift out of sync with it, which is the
 * standard shape for a Media3 player (confirmed against BitChord's and Gramophone's own
 * MediaController-based UI layers, plus Google's own session samples).
 */
@Singleton
class PlayerController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val audioSessionIdProvider: AudioSessionIdProvider,
) {
    val audioSessionId: Int get() = audioSessionIdProvider.id

    private var controller: MediaController? = null
    private val controllerReady = CompletableDeferred<MediaController>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val fadeScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    private var pendingQueueFillJob: kotlinx.coroutines.Job? = null

    private val _connectionFailed = MutableStateFlow(false)

    /** True when the service could not be reached after every retry: no player to observe or command. */
    val connectionFailed: StateFlow<Boolean> = _connectionFailed.asStateFlow()

    init {
        // Created during the first composition, so inside the first frame: starting the service, resolving its token
        // and binding to it are three calls to the system server plus two ExoPlayer instances (~60 ms on Main).
        // Wait 220 ms after frame 1 so Home's initial snapshot layout + first GPU upload finish cleanly before
        // PlaybackService.onCreate() runs, eliminating the ~150 ms startup freeze.
        fadeScope.launch {
            FirstFrame.await()
            delay(220L)
            connect(context, attempt = 0)
        }
    }

    /**
     * Connects to the service, and tries again — a second, two seconds, four, eight — when it does not answer, instead
     * of letting the failure of `get()` take the app down. After the last try [awaitPlayer] fails and
     * [connectionFailed] is set.
     */
    private fun connect(context: Context, attempt: Int) {
        runCatching { context.startService(Intent(context, PlaybackService::class.java)) }
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val controllerFuture = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture.addListener(
            {
                val connected = try {
                    controllerFuture.get()
                } catch (e: Exception) {
                    null
                }
                when {
                    connected != null -> {
                        controller = connected
                        controllerReady.complete(connected)
                    }
                    attempt < MAX_CONNECT_RETRIES ->
                        mainHandler.postDelayed({ connect(context, attempt + 1) }, 1_000L shl attempt)
                    else -> {
                        _connectionFailed.value = true
                        controllerReady.completeExceptionally(IllegalStateException("The playback service did not answer"))
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    /**
     * Resolves once the [MediaController] finishes its async connection (typically well under a
     * second after process start). For state observation, which must not miss anything the
     * controller publishes once attached.
     */
    suspend fun awaitPlayer(): Player = controllerReady.await()

    /**
     * Best-effort synchronous command target: `null` only in the brief window before
     * [controllerReady] resolves. A command tapped that early (before the app has even finished
     * launching its own UI) silently no-ops rather than falling back to some other player
     * reference — there is only ever one real [Player] in this process, the one behind
     * [controller].
     */
    private val player: Player? get() = controller

    // ---- the fade of a change of track ----------------------------------------------------------------------------
    //
    // The app's screens follow this controller's own idea of the state, and Media3 gives it the new track the moment a change is asked for, then corrects
    // it with the service's real state until the service has made the change: a change the service delayed (to fade the old track out) swung the cover
    // of the next track, the old one, the next one... So the descent is done here, and the change is asked for at silence: the service makes it at once
    // and only has the way up left (see SmoothSkip). Nothing is done while paused, with the setting off, or while a crossfade of the Automix runs.

    private var fadingOut = false
    private var hurry = false
    private val pendingChanges = ArrayList<() -> Unit>()
    private var fadeJob: Job? = null

    private fun cancelFade(restoreVolume: Boolean = true) {
        fadeJob?.cancel()
        fadeJob = null
        fadingOut = false
        hurry = false
        pendingChanges.clear()
        if (restoreVolume) {
            player?.let { if (!AutomixSettings.transitionRunning()) it.volume = 1f }
        }
    }

    /** Asks for [change] (a change of track), after a fade down if it should have one. [changes] is false for a press that only restarts the track. */
    private fun changeTrack(changes: Boolean = true, replacePending: Boolean = false, change: (Player) -> Unit) {
        val p = player ?: return
        val busy = AutomixSettings.transitionRunning()
        if (!AutomixSettings.smoothSkipEnabled.value || !changes || busy || !(p.isPlaying || fadingOut)) {
            if (!fadingOut) { change(p); return }
            if (replacePending && fadingOut) {
            // Spamming another track while a fade-out is already running: switch immediately
            // instead of queuing behind another 100ms volume-IPC fade loop.
            cancelFade(restoreVolume = false)
            change(p)
            return
        }
        if (replacePending) pendingChanges.clear()
            // A fade down is under way and this press cannot be faded: it goes after the ones waiting.
            pendingChanges += { change(p) }
            hurry = true
            return
        }
        if (replacePending && fadingOut) {
            // Spamming another track while a fade-out is already running: switch immediately
            // instead of queuing behind another 100ms volume-IPC fade loop.
            cancelFade(restoreVolume = false)
            change(p)
            return
        }
        if (replacePending) pendingChanges.clear()
        pendingChanges += { change(p) }
        if (fadingOut) {
            hurry = true
            return
        }
        fadingOut = true
        hurry = false
        fadeJob = fadeScope.launch {
            var from = p.volume.coerceIn(0f, 1f)
            // Short (see SkipFade): the change is made at once, and the new song comes up from silence at its own pace.
            var ms = SkipFade.descentMs(from)
            var start = android.os.SystemClock.elapsedRealtime()
            var hurried = false
            while (ms > 0L) {
                // The Automix has the volume: the change is asked for now, and its controller unwinds what it was doing.
                if (AutomixSettings.transitionRunning()) break
                if (hurry && !hurried) {
                    hurried = true
                    from = p.volume.coerceIn(0f, 1f)
                    ms = (HURRY_MS * from).toLong().coerceAtLeast(1L)
                    start = android.os.SystemClock.elapsedRealtime()
                }
                val t = ((android.os.SystemClock.elapsedRealtime() - start).toFloat() / ms).coerceIn(0f, 1f)
                p.volume = from * (1f + kotlin.math.cos(Math.PI.toFloat() * t)) / 2f
                if (t >= 1f) break
                delay(FADE_FRAME_MS)
            }
            if (!AutomixSettings.transitionRunning()) p.volume = 0f
            val changes = pendingChanges.toList()
            pendingChanges.clear()
            fadingOut = false
            hurry = false
            fadeJob = null
            changes.forEach { it() }
        }
    }

    fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long = 0L, context: String? = null) {
        if (tracks.isEmpty()) return
        player ?: return
        pendingQueueFillJob?.cancel()
        changeTrack(replacePending = true) { startQueue(it, tracks, startIndex, startPositionMs, context) }
    }

    private fun startQueue(player: Player, tracks: List<Track>, startIndex: Int, startPositionMs: Long, context: String? = null) {
        pendingQueueFillJob?.cancel()
        player.shuffleModeEnabled = false
        val safeStart = startIndex.coerceIn(0, tracks.lastIndex)
        fun itemAt(i: Int) = toMediaItem(
            tracks[i],
            origin = if (i == safeStart) com.ikko.aura.reco.PlayOrigin.MANUAL else com.ikko.aura.reco.PlayOrigin.QUEUE,
            context = context,
        )
        if (tracks.size > 64) {
            player.setMediaItem(itemAt(safeStart), startPositionMs)
            player.prepare()
            player.play()
            // Build and push the remaining queue only once the user is not actively tapping or scrolling,
            // in small spaced chunks so tapping a track then immediately scrolling stays locked at 90 FPS.
            pendingQueueFillJob = fadeScope.launch {
                val prevIdx = safeStart - 1
                val nextIdx = safeStart + 1
                var loadedBeforeCount = 0
                var loadedAfterCount = 0
                // Wait briefly, then add just the immediate prev/next track so skip buttons work right away.
                kotlinx.coroutines.delay(180)
                while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 250L) {
                    kotlinx.coroutines.delay(120)
                }
                if (prevIdx >= 0) {
                    player.addMediaItem(0, itemAt(prevIdx))
                    loadedBeforeCount = 1
                }
                if (nextIdx < tracks.size) {
                    player.addMediaItem(itemAt(nextIdx))
                    loadedAfterCount = 1
                }

                // Wait until the screen has been idle before building and pushing the rest of a huge list.
                while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 900L) {
                    kotlinx.coroutines.delay(220)
                }
                val beforeEnd = (safeStart - loadedBeforeCount).coerceAtLeast(0)
                val afterStart = safeStart + 1 + loadedAfterCount
                val before = if (beforeEnd > 0) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        (0 until beforeEnd).map(::itemAt)
                    }
                } else {
                    emptyList()
                }
                val after = if (afterStart < tracks.size) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        (afterStart until tracks.size).map(::itemAt)
                    }
                } else {
                    emptyList()
                }
                if (before.isNotEmpty()) {
                    var offset = 0
                    for (chunk in before.chunked(60)) {
                        while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 700L) {
                            kotlinx.coroutines.delay(200)
                        }
                        player.addMediaItems(offset, chunk)
                        offset += chunk.size
                        kotlinx.coroutines.delay(32)
                    }
                }
                if (after.isNotEmpty()) {
                    for (chunk in after.chunked(60)) {
                        while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 700L) {
                            kotlinx.coroutines.delay(200)
                        }
                        player.addMediaItems(chunk)
                        kotlinx.coroutines.delay(32)
                    }
                }
            }
        } else {
            player.setMediaItems(tracks.indices.map(::itemAt), safeStart, startPositionMs)
            player.prepare()
            player.play()
        }
    }

    /**
     * Puts a saved queue back without playing it: loaded, and paused where it was left. [playQueue] always plays.
     */
    fun restoreQueue(
        tracks: List<Track>,
        startIndex: Int,
        startPositionMs: Long,
        shuffle: Boolean,
        repeatMode: Int,
        /** Whether the entry at an index was added by the automatic playback of similar music: its origin is kept. */
        autoplay: (Int) -> Boolean = { false },
    ) {
        if (tracks.isEmpty()) return
        val player = player ?: return
        player.shuffleModeEnabled = false
        player.repeatMode = repeatMode
        player.setMediaItems(
            tracks.mapIndexed { i, track ->
                toMediaItem(track, if (autoplay(i)) com.ikko.aura.reco.PlayOrigin.AUTOPLAY else com.ikko.aura.reco.PlayOrigin.QUEUE)
            },
            startIndex,
            startPositionMs,
        )
        player.prepare()
    }

    fun togglePlayPause() {
        val player = player ?: return
        if (fadingOut) {
            cancelFade(restoreVolume = true)
            player.pause()
            return
        }
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekToDefaultPosition()
        }
        if (player.isPlaying) player.pause() else player.play()
    }

    /** Used by the sleep timer; everything else toggles. */
    fun pause() {
        val player = player ?: return
        if (fadingOut) {
            cancelFade(restoreVolume = true)
        }
        player.pause()
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs)
    }

    fun skipNext() {
        val player = player ?: return
        changeTrack(changes = player.hasNextMediaItem()) { it.seekToNextMediaItem() }
    }

    /** Whether "previous" now only starts the song again (it is past its first seconds) rather than going to the song before. */
    fun previousRestartsSong(): Boolean = (player?.currentPosition ?: 0L) > SKIP_PREVIOUS_RESTART_THRESHOLD_MS

    fun skipPrevious() {
        val player = player ?: return
        if (previousRestartsSong()) {
            player.seekTo(0)
        } else {
            changeTrack(changes = player.hasPreviousMediaItem()) { it.seekToPreviousMediaItem() }
        }
    }

    /**
     * Reorders upcoming media items in ExoPlayer's timeline to match [targetIds], starting from
     * [startIndex] (typically `currentMediaItemIndex + 1`).
     *
     * The items before [startIndex] (including the currently playing item) are never moved or interrupted.
     */
    fun replaceUpcoming(startIndex: Int, upcoming: List<Track>) {
        val player = player ?: return
        if (startIndex !in 0..player.mediaItemCount) return
        player.replaceMediaItems(startIndex, player.mediaItemCount, upcoming.map(::toMediaItem))
    }

    fun reorderUpcoming(startIndex: Int, targetIds: List<String>) {
        val player = player ?: return
        if (startIndex !in 0 until player.mediaItemCount) return
        val currentIds = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toMutableList()
        val limit = targetIds.size.coerceAtMost(currentIds.size)
        for (i in startIndex until limit) {
            val targetId = targetIds[i]
            val currSubIdx = currentIds.subList(i, currentIds.size).indexOf(targetId)
            if (currSubIdx != -1) {
                val actualIdx = i + currSubIdx
                if (actualIdx != i) {
                    player.moveMediaItem(actualIdx, i)
                    val item = currentIds.removeAt(actualIdx)
                    currentIds.add(i, item)
                }
            }
        }
    }

    fun setRepeatMode(@Player.RepeatMode mode: Int) {
        player?.repeatMode = mode
    }

    fun hasQueueSize(expectedSize: Int): Boolean = (player?.mediaItemCount ?: 0) == expectedSize

    fun seekToQueueIndex(index: Int) {
        val player = player ?: return
        if (index in 0 until player.mediaItemCount) changeTrack(changes = index != player.currentMediaItemIndex, replacePending = true) { it.seekTo(index, 0L) }
    }

    /**
     * Drops [tracks] in right after whatever is playing, so "lire ensuite" means the next thing
     * heard rather than the end of an hour-long queue.
     */
    fun playNext(tracks: List<Track>, context: String? = null) {
        if (tracks.isEmpty()) return
        val player = player ?: return
        if (player.mediaItemCount == 0) {
            playQueue(tracks, 0, context = context)
            return
        }
        player.addMediaItems(player.currentMediaItemIndex + 1, tracks.map { toMediaItem(it, com.ikko.aura.reco.PlayOrigin.QUEUE, context) })
    }

    fun addToQueue(
        tracks: List<Track>,
        origin: com.ikko.aura.reco.PlayOrigin = com.ikko.aura.reco.PlayOrigin.QUEUE,
        context: String? = null,
    ) {
        if (tracks.isEmpty()) return
        val player = player ?: return
        if (player.mediaItemCount == 0) {
            playQueue(tracks, 0, context = context)
            return
        }
        player.addMediaItems(tracks.map { toMediaItem(it, origin, context) })
    }

    fun moveInQueue(from: Int, to: Int) {
        val player = player ?: return
        if (from == to) return
        if (from !in 0 until player.mediaItemCount) return
        player.moveMediaItem(from, to.coerceIn(0, player.mediaItemCount - 1))
    }

    /**
     * Empties the queue apart from what is playing.
     *
     * Keeping the current track is what "vider la file" means everywhere it exists: you are
     * clearing what is *coming*, not stopping the song you are listening to. Removing everything
     * would stop playback, which is a different action and one nobody reaches for from a queue.
     */
    fun clearQueueExceptCurrent() {
        val player = player ?: return
        val keep = player.currentMediaItemIndex
        if (player.mediaItemCount <= 1) return
        if (keep + 1 < player.mediaItemCount) player.removeMediaItems(keep + 1, player.mediaItemCount)
        if (keep > 0) player.removeMediaItems(0, keep)
    }

    fun removeFromQueue(index: Int) {
        val player = player ?: return
        if (index in 0 until player.mediaItemCount) player.removeMediaItem(index)
    }

    /**
     * Attaches real artwork bytes to the current [MediaItem] so the lock-screen/notification can
     * show it. [Track.artworkUri] is the audio file's own content URI (there's no reliable image
     * URI for MediaStore audio on modern Android), so it can't be handed to
     * [MediaMetadata.Builder.setArtworkUri] directly — Media3's notification builder does a plain
     * bitmap decode on whatever URI it's given, and decoding an audio stream as an image fails
     * silently (confirmed via logcat: "Could not decode image data"). [bitmap] is expected to
     * already be decoded via the same [android.content.ContentResolver.loadThumbnail] path
     * [com.ikko.aura.ui.components.AlbumArtCache] uses elsewhere in the app, which does know how
     * to pull a thumbnail out of an audio file.
     *
     * [mediaId] is checked against the current item before applying: the bitmap load this
     * follows is async, so a fast skip could otherwise land this track's artwork on whatever the
     * user has since skipped to.
     */
    /** A cover lives in the queue only while its song plays: left on every song played, a long session kept one JPEG each. */
    private fun stripOtherArtwork(player: Player, keep: Int) {
        val carries = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaMetadata.artworkData != null }
        for (i in artworkIndicesToStrip(carries, keep)) {
            val item = player.getMediaItemAt(i)
            val bare = item.mediaMetadata.buildUpon().setArtworkData(null, null).build()
            player.replaceMediaItem(i, item.buildUpon().setMediaMetadata(bare).build())
        }
    }

    suspend fun updateItemArtwork(mediaId: String, bitmap: Bitmap) {
        // Once per item. Replacing the playing item is not free: the player announces a playlist change, the view model
        // reads a "new" current track, reads its palette, and lands back here. With repeat-one on, the two items the loop
        // bounced between (after the queue was restored on a launch) kept replacing each other's artwork for ever — the
        // position bar, the lyrics and the names flickered twice a second. An item that already carries its cover has
        // nothing to be replaced with.
        player?.let { p ->
            val i = p.currentMediaItemIndex
            stripOtherArtwork(p, i)
            if (i in 0 until p.mediaItemCount) {
                val item = p.getMediaItemAt(i)
                if (item.mediaId == mediaId && item.mediaMetadata.artworkData != null) return
            }
        }
        // JPEG encoding a cover is tens of milliseconds and used to run on the caller's thread —
        // which was the main one, so every track change spent that budget inside a frame. Only
        // the Media3 call afterwards has to be on the main thread.
        val bytes = withContext(Dispatchers.Default) {
            ByteArrayOutputStream().use { stream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)
                stream.toByteArray()
            }
        }
        val player = player ?: return
        val index = player.currentMediaItemIndex
        if (index !in 0 until player.mediaItemCount) return
        val current = player.getMediaItemAt(index)
        if (current.mediaId != mediaId) return
        val updatedMetadata = current.mediaMetadata.buildUpon()
            .setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .build()
        player.replaceMediaItem(index, current.buildUpon().setMediaMetadata(updatedMetadata).build())
    }

    private fun toMediaItem(
        track: Track,
        origin: com.ikko.aura.reco.PlayOrigin = com.ikko.aura.reco.PlayOrigin.QUEUE,
        context: String? = null,
    ): MediaItem {
        val extras = android.os.Bundle().apply {
            putString(ListenExtras.ORIGIN, origin.name)
            if (context != null) putString(ListenExtras.CONTEXT, context)
        }
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(track.contentUri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setExtras(extras)
                    .build(),
            )
            .build()
    }

    companion object {
        private const val SKIP_PREVIOUS_RESTART_THRESHOLD_MS = 3_000L
        private const val MAX_CONNECT_RETRIES = 4
        private const val HURRY_MS = 100L
        private const val FADE_FRAME_MS = 16L
    }
}
