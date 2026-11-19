package com.ikko.aura.player

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.ikko.aura.playback.TrackResolver
import com.ikko.aura.source.TrackKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.ikko.aura.util.mapBounded

/**
 * Where a queued item becomes something playable. Every controller adds items through here — Aura's own screens, a
 * headset, the system's own resume — so this is the one place a track is turned into a source: they hand over a
 * mediaId, and it is answered with the address to play it from now.
 *
 * For a local track the answer is the URI the item already carries, and it is returned untouched. If nothing resolves
 * the item is kept as it came: refusing it would leave the queue as it was while the screens, which mirror the queue
 * position for position, had already moved on, and an item that cannot be played is playback recovery's to handle.
 */
class AuraSessionCallback(
    private val resolver: TrackResolver,
    private val snapshots: QueueSnapshotStore,
    private val scope: CoroutineScope,
) : MediaSession.Callback {

    /**
     * Everything to every controller, as the default is, except the queue to the one that makes the notification.
     *
     * The commands of that controller are the ones media3 gives to the platform's session (the lock screen, the output switcher, a Bluetooth car
     * stereo), and with the queue among them it republishes the whole queue there at every change of the timeline, which is at every song skipped: a
     * description of each song through a parcel and a call to the system, on the main thread, and the longer the queue the longer it takes (a ninth of
     * the main thread's time while skipping a library of a thousand songs, in frames of 30 to 60 ms). What those show is the song playing, its buttons and
     * its progress, which they keep getting; only a list of what comes next, which a car stereo might have offered, is not told. The notification itself
     * needs no queue: it is made of the song playing and of what the player can do.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        if (!session.isMediaNotificationController(controller)) return super.onConnect(session, controller)
        return MediaSession.ConnectionResult.accept(
            MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS,
            MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon().remove(androidx.media3.common.Player.COMMAND_GET_TIMELINE).build(),
        )
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> {
        val result = SettableFuture.create<MutableList<MediaItem>>()
        scope.launch {
            val keys = mediaItems.map { TrackKey(it.mediaId) }.distinct()
            val byKey = runCatching { resolver.candidatesForAll(keys) }.getOrDefault(emptyMap())
            result.set(
                ArrayList(
                    mediaItems.mapBounded(RESOLVE_PARALLELISM) { item ->
                        val preloaded = byKey[TrackKey(item.mediaId)]?.firstOrNull()
                        if (preloaded != null) {
                            if (item.localConfiguration?.uri?.toString() == preloaded.uri) item
                            else item.buildUpon().setUri(preloaded.uri).setMimeType(preloaded.mimeType).build()
                        } else {
                            resolveOrKeep(item)
                        }
                    },
                ),
            )
        }.invokeOnCompletion {
            // The service went away mid-way (its scope cancelled): the items as they came, rather than a future that
            // never completes and a controller left waiting on it.
            if (!result.isDone) result.set(mediaItems)
        }
        return result
    }

    /**
     * The play button of a headset or the lock screen, pressed after the process was killed: the system asks the session
     * to resume what was playing. It is answered from the queue written down by [QueueSnapshotWriter], with each item
     * resolved afresh. Nothing to resume — or nothing that resolves — is a refusal, which is what the default always was.
     */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        scope.launch {
            val resumed = runCatching { resumable() }.getOrNull()
            if (resumed != null) result.set(resumed) else result.setException(UnsupportedOperationException("nothing to resume"))
        }.invokeOnCompletion {
            if (!result.isDone) result.setException(UnsupportedOperationException("the session was released"))
        }
        return result
    }

    private suspend fun resumable(): MediaSession.MediaItemsWithStartPosition? {
        val saved = snapshots.read() ?: return null
        val ids = saved.items.map { it.id }.distinct()
        val byKey = runCatching { resolver.candidatesForAll(ids.map(::TrackKey)) }.getOrDefault(emptyMap())
        val addressOf = ids.mapNotNull { id ->
            byKey[TrackKey(id)]?.firstOrNull()?.uri?.let { id to it }
        }.toMap()
        val snapshot = saved.surviving { it in addressOf } ?: return null
        val items = snapshot.items.map { entry ->
            MediaItem.Builder()
                .setMediaId(entry.id)
                .setUri(addressOf.getValue(entry.id))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(entry.title.ifEmpty { null })
                        .setArtist(entry.artist.ifEmpty { null })
                        .setAlbumTitle(entry.album.ifEmpty { null })
                        // Kept, so that what the automatic playback added is still told apart once the queue is written again.
                        .apply {
                            if (entry.autoplay) {
                                setExtras(android.os.Bundle().apply { putString(ListenExtras.ORIGIN, com.ikko.aura.reco.PlayOrigin.AUTOPLAY.name) })
                            }
                        }
                        .build(),
                )
                .build()
        }
        return MediaSession.MediaItemsWithStartPosition(items, snapshot.index, snapshot.positionMs)
    }

    private suspend fun resolveOrKeep(item: MediaItem): MediaItem {
        val best = runCatching { resolver.candidates(TrackKey(item.mediaId), item.mediaMetadata.title?.toString(), item.mediaMetadata.artist?.toString()).firstOrNull() }.getOrNull()
            ?: return item
        // The cover update (PlayerController.updateItemArtwork) replaces an item and comes through here as well: one
        // already on the right address is returned as it is, with the metadata it has just been given.
        if (item.localConfiguration?.uri?.toString() == best.uri) return item
        return item.buildUpon().setUri(best.uri).setMimeType(best.mimeType).build()
    }

    private companion object {
        /** Lookups resolved at once: Room reads in parallel on its pool of connections. */
        const val RESOLVE_PARALLELISM = 8
    }
}
