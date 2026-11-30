package com.ikko.aura.data

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.source.ytm.YtmAlbumRef

/**
 * One entry in "Recherches récentes": remembers the actual item the listener tapped
 * (an album, an artist, or a track — local or online) so tapping it later jumps straight
 * to that page or plays that song instead of re-running a text query.
 *
 * Legacy plain-text queries already stored in DataStore still decode cleanly as [Query].
 */
@Immutable
sealed interface RecentSearchItem {
    /** Stable key used to deduplicate and promote re-selected entries to the top. */
    val dedupKey: String

    @Immutable
    data class LocalArtist(
        val artistId: Long,
        val name: String,
    ) : RecentSearchItem {
        override val dedupKey: String get() = "la:$artistId"
    }

    @Immutable
    data class RemoteArtist(
        val sourceId: String,
        val name: String,
    ) : RecentSearchItem {
        override val dedupKey: String get() = "ra:$sourceId:${name.trim().lowercase()}"
    }

    @Immutable
    data class LocalAlbum(
        val albumId: Long,
        val title: String,
        val artist: String,
        val artworkUri: String?,
    ) : RecentSearchItem {
        override val dedupKey: String get() = "lalb:$albumId"
    }

    @Immutable
    data class RemoteAlbum(
        val remoteId: String,
        val title: String,
        val artist: String,
        val thumbnailUrl: String?,
    ) : RecentSearchItem {
        override val dedupKey: String get() = "ralb:$remoteId"
    }

    @Immutable
    data class TrackEntry(
        val id: String,
        val title: String,
        val artist: String,
        val album: String,
        val artistId: Long,
        val albumId: Long,
        val artworkUri: String?,
        val contentUri: String,
        val durationMs: Long,
        val remoteAlbumId: String?,
        val sourceLabel: String,
    ) : RecentSearchItem {
        override val dedupKey: String get() = "tr:$id"

        fun toTrack(): Track = Track(
            id = id,
            title = title,
            artist = artist,
            album = album,
            artistId = artistId,
            albumId = albumId,
            artworkUri = artworkUri?.takeIf { it.isNotBlank() }?.let(Uri::parse),
            contentUri = Uri.parse(contentUri),
            durationMs = durationMs,
            remoteAlbumId = remoteAlbumId?.takeIf { it.isNotBlank() },
        )
    }

    /** Backwards-compatible entry for plain-text queries stored prior to rich recent items. */
    @Immutable
    data class Query(val query: String) : RecentSearchItem {
        override val dedupKey: String get() = "q:${query.trim().lowercase()}"
    }

    companion object {
        private const val VERSION = "v2"
        private const val TYPE_LOCAL_ARTIST = "la"
        private const val TYPE_REMOTE_ARTIST = "ra"
        private const val TYPE_LOCAL_ALBUM = "lalb"
        private const val TYPE_REMOTE_ALBUM = "ralb"
        private const val TYPE_TRACK = "tr"

        fun fromLocalArtist(artist: Artist): LocalArtist =
            LocalArtist(artistId = artist.id, name = artist.name)

        fun fromRemoteArtist(sourceId: String, name: String): RemoteArtist =
            RemoteArtist(sourceId = sourceId, name = name)

        fun fromLocalAlbum(album: Album): LocalAlbum =
            LocalAlbum(
                albumId = album.id,
                title = album.title,
                artist = album.artist,
                artworkUri = album.artworkUri?.toString(),
            )

        fun fromRemoteAlbum(album: YtmAlbumRef): RemoteAlbum =
            RemoteAlbum(
                remoteId = album.id,
                title = album.title,
                artist = album.artist,
                thumbnailUrl = album.thumbnailUrl,
            )

        fun fromTrack(track: Track, sourceLabel: String): TrackEntry =
            TrackEntry(
                id = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                artistId = track.artistId,
                albumId = track.albumId,
                artworkUri = track.artworkUri?.toString(),
                contentUri = track.contentUri.toString(),
                durationMs = track.durationMs,
                remoteAlbumId = track.remoteAlbumId,
                sourceLabel = sourceLabel,
            )

        /** Encodes one entry to a single line safe for newline-delimited DataStore storage. */
        fun encode(item: RecentSearchItem): String = when (item) {
            is LocalArtist -> listOf(VERSION, TYPE_LOCAL_ARTIST, item.artistId.toString(), esc(item.name)).joinToString("\t")
            is RemoteArtist -> listOf(VERSION, TYPE_REMOTE_ARTIST, esc(item.sourceId), esc(item.name)).joinToString("\t")
            is LocalAlbum -> listOf(
                VERSION, TYPE_LOCAL_ALBUM, item.albumId.toString(),
                esc(item.title), esc(item.artist), esc(item.artworkUri.orEmpty()),
            ).joinToString("\t")
            is RemoteAlbum -> listOf(
                VERSION, TYPE_REMOTE_ALBUM, esc(item.remoteId),
                esc(item.title), esc(item.artist), esc(item.thumbnailUrl.orEmpty()),
            ).joinToString("\t")
            is TrackEntry -> listOf(
                VERSION, TYPE_TRACK, esc(item.id), esc(item.title), esc(item.artist), esc(item.album),
                item.artistId.toString(), item.albumId.toString(),
                esc(item.artworkUri.orEmpty()), esc(item.contentUri), item.durationMs.toString(),
                esc(item.remoteAlbumId.orEmpty()), esc(item.sourceLabel),
            ).joinToString("\t")
            is Query -> item.query.trim().replace('\n', ' ').replace('\r', ' ')
        }

        /** Decodes a stored line; legacy plain-text lines without the `v2\t` prefix become [Query]. */
        fun decode(rawLine: String): RecentSearchItem? {
            if (rawLine.isBlank()) return null
            if (!rawLine.startsWith("$VERSION\t")) {
                val q = rawLine.trim()
                return if (q.isNotEmpty()) Query(q) else null
            }
            val parts = rawLine.split('\t')
            if (parts.size < 3) return null
            return when (parts[1]) {
                TYPE_LOCAL_ARTIST -> {
                    val id = parts.getOrNull(2)?.toLongOrNull() ?: return null
                    val name = unesc(parts.getOrNull(3) ?: return null).takeIf { it.isNotBlank() } ?: return null
                    LocalArtist(id, name)
                }
                TYPE_REMOTE_ARTIST -> {
                    val sourceId = unesc(parts.getOrNull(2) ?: return null).takeIf { it.isNotBlank() } ?: return null
                    val name = unesc(parts.getOrNull(3) ?: return null).takeIf { it.isNotBlank() } ?: return null
                    RemoteArtist(sourceId, name)
                }
                TYPE_LOCAL_ALBUM -> {
                    val id = parts.getOrNull(2)?.toLongOrNull() ?: return null
                    val title = unesc(parts.getOrNull(3) ?: return null).takeIf { it.isNotBlank() } ?: return null
                    val artist = unesc(parts.getOrNull(4).orEmpty())
                    val art = unesc(parts.getOrNull(5).orEmpty()).takeIf { it.isNotBlank() }
                    LocalAlbum(id, title, artist, art)
                }
                TYPE_REMOTE_ALBUM -> {
                    val remoteId = unesc(parts.getOrNull(2) ?: return null).takeIf { it.isNotBlank() } ?: return null
                    val title = unesc(parts.getOrNull(3) ?: return null).takeIf { it.isNotBlank() } ?: return null
                    val artist = unesc(parts.getOrNull(4).orEmpty())
                    val thumb = unesc(parts.getOrNull(5).orEmpty()).takeIf { it.isNotBlank() }
                    RemoteAlbum(remoteId, title, artist, thumb)
                }
                TYPE_TRACK -> {
                    val id = unesc(parts.getOrNull(2) ?: return null).takeIf { it.isNotBlank() } ?: return null
                    val title = unesc(parts.getOrNull(3) ?: return null).takeIf { it.isNotBlank() } ?: return null
                    val artist = unesc(parts.getOrNull(4).orEmpty())
                    val album = unesc(parts.getOrNull(5).orEmpty())
                    val artistId = parts.getOrNull(6)?.toLongOrNull() ?: 0L
                    val albumId = parts.getOrNull(7)?.toLongOrNull() ?: 0L
                    val art = unesc(parts.getOrNull(8).orEmpty()).takeIf { it.isNotBlank() }
                    val content = unesc(parts.getOrNull(9) ?: return null).takeIf { it.isNotBlank() } ?: return null
                    val durationMs = parts.getOrNull(10)?.toLongOrNull() ?: 0L
                    val remoteAlbumId = unesc(parts.getOrNull(11).orEmpty()).takeIf { it.isNotBlank() }
                    val sourceLabel = unesc(parts.getOrNull(12).orEmpty())
                    TrackEntry(id, title, artist, album, artistId, albumId, art, content, durationMs, remoteAlbumId, sourceLabel)
                }
                else -> null
            }
        }

        fun decodeList(raw: String?): List<RecentSearchItem> {
            if (raw.isNullOrBlank()) return emptyList()
            val seen = HashSet<String>()
            val out = ArrayList<RecentSearchItem>()
            for (line in raw.split('\n')) {
                val item = decode(line) ?: continue
                if (seen.add(item.dedupKey)) out += item
            }
            return out
        }

        fun encodeList(items: List<RecentSearchItem>): String =
            items.joinToString("\n") { encode(it) }

        /** Places [item] at the front of [existing], removing any older duplicate and capping at [maxSize]. */
        fun upsert(existing: List<RecentSearchItem>, item: RecentSearchItem, maxSize: Int): List<RecentSearchItem> {
            val filtered = existing.filterNot { it.dedupKey == item.dedupKey }
            return (listOf(item) + filtered).take(maxSize.coerceAtLeast(1))
        }

        private fun esc(s: String): String {
            if (s.isEmpty()) return s
            val sb = StringBuilder(s.length)
            for (c in s) {
                when (c) {
                    '%' -> sb.append("%25")
                    '\t' -> sb.append("%09")
                    '\n' -> sb.append("%0A")
                    '\r' -> sb.append("%0D")
                    else -> sb.append(c)
                }
            }
            return sb.toString()
        }

        private fun unesc(s: String): String {
            if ('%' !in s) return s
            val sb = StringBuilder(s.length)
            var i = 0
            while (i < s.length) {
                if (s[i] == '%' && i + 2 < s.length) {
                    when (s.substring(i + 1, i + 3).uppercase()) {
                        "25" -> { sb.append('%'); i += 3; continue }
                        "09" -> { sb.append('\t'); i += 3; continue }
                        "0A" -> { sb.append('\n'); i += 3; continue }
                        "0D" -> { sb.append('\r'); i += 3; continue }
                    }
                }
                sb.append(s[i++])
            }
            return sb.toString()
        }
    }
}
