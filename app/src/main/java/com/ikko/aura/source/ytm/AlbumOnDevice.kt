package com.ikko.aura.source.ytm

import com.ikko.aura.data.model.Track

/**
 * What the app has of one album: the songs it [known] (offered by their source, or downloaded), and among them those that are files of the
 * device, [downloaded], in album order. From it an album's page knows, at once, whether it is the album on the device (and then whether all of
 * it is: the check in place of the source switch) or one that waits for its source.
 */
class AlbumOnDevice(val known: List<Track>, val downloaded: List<Track>) {
    /** Any of the album is a file of the device: what the "Local" side of the source switch has to show. */
    val hasLocal: Boolean get() = downloaded.isNotEmpty()

    /** Every song of the album the app knows is downloaded (and there is at least one): the page shows the check, not the source switch. */
    val complete: Boolean get() = downloaded.isNotEmpty() && downloaded.size >= known.size

    companion object {
        val None = AlbumOnDevice(emptyList(), emptyList())

        /** [candidates] are the album's known songs, as they are kept (a song with no known place on the album after those that have one); [doneKeys] the keys of the downloads that have finished (others' included). */
        fun of(candidates: List<Track>, doneKeys: Set<String>): AlbumOnDevice =
            AlbumOnDevice(candidates, candidates.filter { it.id in doneKeys }.sortedBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE })
    }
}
