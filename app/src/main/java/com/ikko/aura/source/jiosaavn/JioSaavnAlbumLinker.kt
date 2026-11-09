package com.ikko.aura.source.jiosaavn

import com.ikko.aura.catalog.CatalogDao
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gives an album to the JioSaavn songs saved without one.
 *
 * A song kept before the album was recorded with it (or from a listing that does not name it) was in the library as a lone title: it had no album
 * page, grouped with no album of the library, and its artist's page could not list its album. The catalogue is asked once for each such song,
 * and the album it names is written on the song; from then on it is an album like any other.
 */
@Singleton
class JioSaavnAlbumLinker @Inject constructor(
    private val dao: CatalogDao,
    private val client: JioSaavnClient,
) {
    suspend fun linkMissing() {
        for (row in dao.jioSaavnWithoutAlbum().take(MAX_PER_RUN)) {
            val song = client.songDetails(row.key.substringAfter(':')) ?: continue
            val albumId = song.moreInfo.album_id.takeIf { it.isNotBlank() } ?: continue
            dao.attachAlbum(row.key, JioSaavnTracks.unescape(song.moreInfo.album).ifBlank { row.title }, jioSaavnAlbumRef(albumId))
        }
    }

    private companion object {
        const val MAX_PER_RUN = 60
    }
}
