package com.ikko.aura.viewmodel

import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.source.jiosaavn.JioSaavnClient
import com.ikko.aura.source.jiosaavn.JioSaavnTracks
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmLibrary
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first

/**
 * What an artist's page has besides YouTube Music's: the artist's songs on JioSaavn and, from them, their albums, and what the user keeps or has downloaded
 * of the artist from any source. They complete the page (a source that has an album the others lack, a song the user added that the page's own search did
 * not list) instead of being a page of their own: an artist is one page, whichever song led to it.
 */
@Singleton
class ArtistOtherSources @Inject constructor(
    private val jioSaavn: JioSaavnClient,
    private val library: YtmLibrary,
    private val sources: com.ikko.aura.source.remote.RemoteSources,
) {
    class Found(val tracks: List<Track>, val albums: List<YtmAlbumRef>)

    suspend fun of(name: String): Found {
        val key = ArtistNames.primaryKey(ArtistNames.askName(name))
        fun isOf(t: Track) = ArtistNames.creditsOf(t.artist, t.title).any { ArtistNames.primaryKey(it) == key }
        val saavn = runCatching { jioSaavn.searchSongsOrThrow(name, SAAVN_COUNT).map(JioSaavnTracks::trackOf) }.getOrDefault(emptyList()).filter(::isOf)
        val mine = runCatching { library.observeKept().first() }.getOrDefault(emptyList()).filter(::isOf)
        // The servers the user added (Subsonic...): their songs by that artist, and the albums they list for the name.
        val servers = runCatching {
            coroutineScope {
                sources.active().map { handle ->
                    async {
                        runCatching {
                            val songs = handle.client.search(name).songs
                                .map { com.ikko.aura.source.remote.RemoteTracks.trackOf(handle.config.id, it, handle.client) }
                                .filter(::isOf)
                            val refs = handle.client.artistAlbums(name).map { a ->
                                YtmAlbumRef(
                                    "${handle.config.id}:${a.id}", a.title, a.artist,
                                    handle.client.coverUrl(a.coverId, com.ikko.aura.source.remote.RemoteTracks.COVER_PX),
                                )
                            }
                            songs to refs
                        }.getOrNull()
                    }
                }.mapNotNull { it.await() }
            }
        }.getOrDefault(emptyList())
        val tracks = (mine + servers.flatMap { it.first } + saavn).distinctBy { it.id }
        val serverAlbums = servers.flatMap { it.second }
        val albums = tracks.filter { it.remoteAlbumId != null && it.album.isNotBlank() }
            .groupBy { it.remoteAlbumId }
            .map { (ref, songs) ->
                val first = songs.first()
                YtmAlbumRef(ref.orEmpty(), first.album, first.artist, first.artworkUri?.toString())
            }
        return Found(tracks, (serverAlbums + albums).distinctBy { it.id })
    }

    private companion object {
        const val SAAVN_COUNT = 30
    }
}
