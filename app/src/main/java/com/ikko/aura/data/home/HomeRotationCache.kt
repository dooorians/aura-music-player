package com.ikko.aura.data.home

import com.ikko.aura.data.deezer.DeezerChartAlbum
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.BlockedArtist
import com.ikko.aura.reco.RecoItem

/**
 * Snapshot of the inputs that actually feed [HomeRotation.arrange].
 * Excludes playback-volatile inputs (`recentAlbumIds`, `playCounts`, `recentTrackIds`,
 * `favoriteIds`, `homeCardOrder`, `homeCardHidden`, `playlists`) so rapid track taps
 * never trigger off-screen rotation recomputation once Home sections are settled.
 */
data class RotationInputsKey(
    val seed: Long,
    val recoConsent: Boolean,
    val recoItems: Map<String, List<RecoItem>>,
    val externalTags: Map<String, Set<String>>,
    val chartAlbums: Map<Int, List<DeezerChartAlbum>>,
    val blockedArtists: List<BlockedArtist>,
    val refusedAlbums: Set<String>,
    val chosenArtists: List<String>,
    val chosenPool: List<DeezerChartAlbum>,
    val allAlbums: List<Album>,
    val kept: List<Track>,
    val aux: Any?,
    val unopenableCount: Int = 0,
)

data class CachedRotationResult(
    val sections: List<HomeSection>,
    val context: RotationContext,
)

/**
 * Thread-safe single-entry cache for [HomeRotation.arrange] output.
 * Reuses the previous `(sections, context)` when Home sections are already settled and
 * none of the rotation-relevant inputs in [RotationInputsKey] changed.
 */
class HomeRotationCache {
    private val lock = Any()
    private var lastKey: RotationInputsKey? = null
    private var lastResult: CachedRotationResult? = null

    inline fun getOrCompute(
        sectionsSettled: Boolean,
        key: RotationInputsKey,
        compute: () -> CachedRotationResult,
    ): CachedRotationResult {
        if (sectionsSettled) {
            peek(key)?.let { return it }
        }
        val computed = compute()
        store(key, computed)
        return computed
    }

    fun peek(key: RotationInputsKey): CachedRotationResult? = synchronized(lock) {
        if (lastKey == key) lastResult else null
    }

    fun store(key: RotationInputsKey, result: CachedRotationResult) {
        synchronized(lock) {
            lastKey = key
            lastResult = result
        }
    }

    fun clear() {
        synchronized(lock) {
            lastKey = null
            lastResult = null
        }
    }
}

/**
 * Bounded, allocation-light selection helpers for Home carousels.
 */
object HomeSelectionHelpers {
    private class AlbumBest(
        val album: Album,
        var bestYear: Int = 0,
        var bestYearRank: Int = Int.MAX_VALUE,
        var bestYearOrder: Int = -1,
        var bestAnyRank: Int = Int.MAX_VALUE,
        var bestAnyOrder: Int = -1,
    )

    /**
     * Selects up to [limit] albums in the exact same order as sorting all tracks with `year > 0`
     * by `(year DESC, dailyRank ASC)` followed by all tracks by `(dailyRank ASC)`, deduplicated by
     * album id — in a single O(N) pass over [allTracks] without sorting or concatenating all tracks.
     */
    fun selectNewAlbums(
        allTracks: List<Track>,
        albumsById: Map<Long, Album>,
        allAlbums: List<Album>,
        day: Long,
        limit: Int,
    ): List<Album> {
        if (limit <= 0) return emptyList()
        if (allTracks.isEmpty() || albumsById.isEmpty()) return allAlbums.take(limit)

        val perAlbum = HashMap<Long, AlbumBest>(minOf(albumsById.size * 2, 1024))
        for (idx in allTracks.indices) {
            val t = allTracks[idx]
            val album = albumsById[t.albumId] ?: continue
            val rank = HomeWidgetRules.dailyRank(t.id, day)
            val entry = perAlbum.getOrPut(t.albumId) { AlbumBest(album) }
            if (t.year > 0) {
                if (
                    entry.bestYearOrder < 0 ||
                    t.year > entry.bestYear ||
                    (t.year == entry.bestYear && rank < entry.bestYearRank)
                ) {
                    entry.bestYear = t.year
                    entry.bestYearRank = rank
                    entry.bestYearOrder = idx
                }
            }
            if (entry.bestAnyOrder < 0 || rank < entry.bestAnyRank) {
                entry.bestAnyRank = rank
                entry.bestAnyOrder = idx
            }
        }
        if (perAlbum.isEmpty()) return allAlbums.take(limit)

        val dated = ArrayList<AlbumBest>()
        val undated = ArrayList<AlbumBest>()
        for (entry in perAlbum.values) {
            if (entry.bestYearOrder >= 0) dated.add(entry) else undated.add(entry)
        }

        dated.sortWith(
            compareByDescending<AlbumBest> { it.bestYear }
                .thenBy { it.bestYearRank }
                .thenBy { it.bestYearOrder },
        )

        val out = ArrayList<Album>(limit)
        val datedCount = minOf(limit, dated.size)
        for (i in 0 until datedCount) {
            out.add(dated[i].album)
        }
        if (out.size < limit && undated.isNotEmpty()) {
            undated.sortWith(
                compareBy<AlbumBest> { it.bestAnyRank }
                    .thenBy { it.bestAnyOrder },
            )
            val remaining = minOf(limit - out.size, undated.size)
            for (i in 0 until remaining) {
                out.add(undated[i].album)
            }
        }
        return out
    }

    /**
     * Lazily selects up to [limit] distinct tracks in priority order (`recentTracks`, `favTracks`,
     * `topTracks`, `allTracks`) without concatenating full track lists.
     */
    fun selectQuickTracks(
        recentTracks: List<Track>,
        favTracks: List<Track>,
        topTracks: List<Track>,
        allTracks: List<Track>,
        limit: Int,
    ): List<Track> {
        if (limit <= 0) return emptyList()
        val out = ArrayList<Track>(limit)
        val seen = HashSet<String>(limit * 2)
        fun drain(list: List<Track>): Boolean {
            for (t in list) {
                if (seen.add(t.id)) {
                    out.add(t)
                    if (out.size >= limit) return true
                }
            }
            return false
        }
        if (drain(recentTracks)) return out
        if (drain(favTracks)) return out
        if (drain(topTracks)) return out
        drain(allTracks)
        return out
    }
}
