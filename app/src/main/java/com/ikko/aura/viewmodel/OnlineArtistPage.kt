package com.ikko.aura.viewmodel

import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.authority.ArtistDiscographies
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.source.ytm.YtmSong
import kotlinx.coroutines.awaitAll
import com.ikko.aura.source.ytm.YtmLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * An artist's page on the sources, loaded into [state]: the page at once with what the name alone allows, then checked against the
 * artist's real discography (what is not theirs goes, the type and the year of each release come in), then completed with the albums
 * it lacked. Used by the online page itself and by the library's page when its switch goes to "En ligne": the same page, other songs.
 */
class OnlineArtistPage(
    private val name: String,
    private val client: YtmClient,
    private val discographies: ArtistDiscographies,
    private val scope: CoroutineScope,
    /** Where the artists close to this one come from (free, no key); none: the page has no such section. */
    private val deezer: com.ikko.aura.data.deezer.DeezerClient? = null,
    /** The other sources' songs and albums of the artist, and the user's own: they complete what YouTube Music lists, without doubles. */
    private val others: ArtistOtherSources? = null,
) {
    // A page already loaded in this run is there at once, with everything it had: no placeholders for what is already known.
    private val cached = ArtistPageCache.get(name)
    private val _state = MutableStateFlow(cached ?: YtmArtistState(name = name))
    val state: StateFlow<YtmArtistState> = _state.asStateFlow()
    private var started = false

    init {
        scope.launch { _state.collect { if (!it.loading && !it.failed) ArtistPageCache.put(name, it) } }
    }

    /** What a song is called, for comparing it with the same song elsewhere: what is in brackets or after a dash is left out. */
    private fun norm(s: String) = s.lowercase().replace(ASIDE, "").replace(AFTER_DASH, "").filter { it.isLetterOrDigit() }

    /**
     * The line under each of the artist's first songs, complete ("Album - Single · 2026", "Album · 2018"), by the song's name: asked of
     * the catalogue with the page, so the lines are there with the rows and not filled in, in two steps, afterwards. The album comes
     * from the artist's popular songs (or a search for the song when it is not among them), its kind and its year from the artist's
     * list of releases.
     */
    private suspend fun deezerSubtitles(songs: List<YtmSong>): Map<String, String> {
        val source = deezer ?: return emptyMap()
        val key = com.ikko.aura.reco.ArtistNames.primaryKey(name)
        val me = runCatching { source.searchArtist(name, 5) }.getOrNull()
            ?.firstOrNull { com.ikko.aura.reco.ArtistNames.primaryKey(it.name) == key } ?: return emptyMap()
        val releases = runCatching { source.getArtistAlbums(me.id, 100) }.getOrDefault(emptyList())
        fun subtitleOf(albumTitle: String): String {
            val release = releases.firstOrNull { norm(it.title) == norm(albumTitle) }
            val kind = when (release?.recordType) { "single" -> " - Single"; "ep" -> " - EP"; else -> "" }
            val year = release?.releaseDate?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
            return albumTitle + kind + (year?.let { " · $it" } ?: "")
        }
        val out = LinkedHashMap<String, String>()
        for (t in runCatching { source.getArtistTopTracks(me.id, 100) }.getOrDefault(emptyList())) {
            val album = t.albumTitle?.takeIf { it.isNotBlank() } ?: continue
            val line = subtitleOf(album)
            out.putIfAbsent(norm(t.titleShort.ifBlank { t.title }), line)
            out.putIfAbsent(norm(t.title), line)
        }
        // The songs shown first that are not among the popular ones: asked one by one, together.
        val missing = songs.filter { norm(it.title) !in out }.take(6)
        if (missing.isNotEmpty()) {
            coroutineScope {
                missing.map { song -> async { song to runCatching { source.songAlbumOf(song.title, name) }.getOrNull() } }.awaitAll()
            }.forEach { (song, album) -> if (!album.isNullOrBlank()) out.putIfAbsent(norm(song.title), subtitleOf(album)) }
        }
        return out
    }

    /** The albums the page lacked of the artist's real discography, found afterwards: they join the page as they come. */
    private fun completeLater(shown: List<YtmAlbumRef>) {
        scope.launch(Dispatchers.IO) {
            val more = runCatching { discographies.completion(name, shown) }.getOrNull() ?: return@launch
            if (more.albums.isEmpty()) return@launch
            _state.update { s ->
                s.copy(albums = (s.albums + more.albums).distinctBy { it.id }, types = s.types + more.types, years = s.years + more.years)
            }
        }
    }

    /** The artists the catalogue lists as close to this one, with their pictures; they join the page when found. */
    private fun findSimilar() {
        val source = deezer ?: return
        scope.launch(Dispatchers.IO) {
            val close = similarArtistsOf(source, name)
            if (close.isEmpty()) return@launch
            _state.update { it.copy(similar = close) }
        }
    }

    private fun present(tracks: List<Track>, albums: List<YtmAlbumRef>, subtitleByTitle: Map<String, String>) {
        findSimilar()
        val (mine, theirAlbums) = discographies.byName(name, tracks, albums)
        _state.value = YtmArtistState(
            loading = false,
            name = name,
            coverUrl = mine.firstOrNull { it.artworkUri != null }?.artworkUri?.toString() ?: theirAlbums.firstOrNull { it.thumbnailUrl != null }?.thumbnailUrl,
            tracks = mine,
            albums = theirAlbums,
            // The albums of the songs come with the page itself: their lines are there with the rows.
            subtitleOf = mine.mapNotNull { t -> subtitleByTitle[norm(t.title)]?.let { t.id to it } }.toMap(),
            // Close artists may already have come in (they are asked for as the page begins): the page does not drop them.
            similar = _state.value.similar,
        )
        findAppearances()
        scope.launch(Dispatchers.IO) {
            val page = runCatching { discographies.verify(name, mine, theirAlbums) }.getOrNull()
            if (page == null) {
                findAlbums(mine, theirAlbums)
                return@launch
            }
            _state.update { it.copy(tracks = page.tracks, albums = page.albums, types = page.types, years = page.years) }
            completeLater(page.albums)
            findAlbums(page.tracks, page.albums)
        }
    }

    /**
     * « Apparaît sur »: the albums of others the album search answered with (the page keeps only the artist's own), opened to check that
     * a song credits the artist, shown at once; then sorted and completed by MusicBrainz when it knows the artist (see [sortAppearances]).
     */
    private fun findAppearances() {
        scope.launch(Dispatchers.IO) {
            val candidates = runCatching { client.searchAlbums(name) }.getOrDefault(emptyList())
                .filter { com.ikko.aura.reco.authority.AppearsOn.isOtherArtist(name, it.artist.removeSuffix(" - Topic")) }
                .distinctBy { it.id }
                .take(MAX_APPEARANCE_CANDIDATES)
            // A few at a time: twenty albums asked of the source at once would hold the rest of the page's requests up.
            val verified = candidates.chunked(5).flatMap { group ->
                coroutineScope {
                    group.map { ref ->
                        async {
                            val songs = runCatching { client.album(ref.id).songs }.getOrDefault(emptyList())
                            ref.takeIf { songs.any { s -> com.ikko.aura.reco.authority.AppearsOn.creditsSong(name, s.artist, s.title) } }
                        }
                    }.awaitAll().filterNotNull()
                }
            }
            // None of the page's own albums, whichever way it came (the artist's own album of the same name).
            fun publish(sorted: Pair<List<YtmAlbumRef>, Map<String, Int>>, done: Boolean) {
                _state.update { s ->
                    val own = s.albums.mapTo(HashSet()) { it.id }
                    s.copy(appearsOn = sorted.first.filter { it.id !in own }, appearsYears = sorted.second, appearsDone = done)
                }
            }
            publish(sortAppearances(verified, null) { null }, done = false)
            val mb = runCatching { discographies.appearances(name) }.getOrNull()
            ensureActive()
            if (mb == null) {
                _state.update { it.copy(appearsDone = true) }
                return@launch
            }
            // What MusicBrainz lists that no checked album is: among the candidates, or else looked for on the source, one search at a
            // time and a bounded number of them (each blocks: leaving the page stops them between two).
            fun sameTitle(ref: YtmAlbumRef, a: com.ikko.aura.data.musicbrainz.MusicBrainzAppearance) =
                com.ikko.aura.reco.TrackIdentity.titleKey(ref.title) == com.ikko.aura.reco.TrackIdentity.titleKey(a.title)
            val found = HashMap<String, YtmAlbumRef>()
            var searches = 0
            for (a in mb.kept) {
                if (verified.any { sameTitle(it, a) }) continue
                ensureActive()
                val hit = candidates.firstOrNull { sameTitle(it, a) } ?: if (searches++ < MAX_APPEARANCE_SEARCHES) {
                    val own = _state.value.albums.mapTo(HashSet()) { it.id }
                    pickSearchHit(runCatching { client.searchAlbums("${a.title} ${a.artist}") }.getOrDefault(emptyList()), a, name, own)
                } else null
                if (hit != null) found[a.releaseGroupId] = hit
            }
            ensureActive()
            // An album's page on the source credits only its main artist, so a candidate rarely proves itself: MusicBrainz listing it
            // is what does; what it files as a commercial compilation goes, wherever it was found.
            publish(sortAppearances(verified, mb.kept, mb.rejected) { found[it.releaseGroupId] }, done = true)
        }
    }

    /**
     * A song of a search comes without its album. Where a single bears the song's own name it is that; for the others the
     * albums are opened, the newest first, until each song is found on one. They fill in as they are found.
     */
    private fun findAlbums(tracks: List<Track>, albums: List<YtmAlbumRef>) {
        val kind = Regex("(?i)\\s*[-(\\[]\\s*(single|ep)\\s*[)\\]]?$")
        // What the catalogue already said stays; the songs it did not know are looked for here.
        val found = _state.value.albumOf.filterValues { it.isNotEmpty() }.toMutableMap()
        // The songs whose whole line the catalogue gave are done.
        val told = _state.value.subtitleOf.keys
        for (t in tracks) if (t.id !in found && t.id !in told) {
            albums.firstOrNull { norm(it.title.replace(kind, "")) == norm(t.title) }?.let { found[t.id] = it.title }
        }
        fun publish() { _state.update { it.copy(albumOf = found.toMap()) } }
        publish()
        for (ref in albums.take(25)) {
            if (tracks.all { it.id in found || it.id in told }) break
            val songs = runCatching { client.album(ref.id).songs }.getOrNull() ?: continue
            val titles = songs.map { norm(it.title) }.toSet()
            var changed = false
            for (t in tracks) if (t.id !in found && t.id !in told && norm(t.title) in titles) { found[t.id] = ref.title; changed = true }
            if (changed) publish()
        }
        // What no album held is said so (an empty name), so its line falls back to the artist instead of staying blank.
        for (t in tracks) if (t.id !in found && t.id !in told) found[t.id] = ""
        publish()
    }

    /**
     * YouTube Music's songs and albums, completed with the other sources': a song is added only when no song of the same name is there already,
     * an album only when no album of the same record is (an edition is the same record), so nothing appears twice.
     */
    private fun merged(tracks: List<Track>, albums: List<YtmAlbumRef>, extra: ArtistOtherSources.Found?): Pair<List<Track>, List<YtmAlbumRef>> {
        if (extra == null) return tracks to albums
        val ids = tracks.mapTo(HashSet()) { it.id }
        val names = tracks.mapTo(HashSet()) { norm(it.title) }
        val outTracks = tracks + extra.tracks.filter { it.id !in ids && names.add(norm(it.title)) }
        val refs = albums.mapTo(HashSet()) { it.id }
        val records = albums.mapTo(HashSet()) { com.ikko.aura.reco.AlbumIdentity.recordKey(it.title) }
        val outAlbums = albums + extra.albums.filter { it.id !in refs && records.add(com.ikko.aura.reco.AlbumIdentity.recordKey(it.title)) }
        return outTracks to outAlbums
    }

    /** Loads the page once: asking again while it is there does nothing. */
    fun start() {
        if (started) return
        started = true
        // Already loaded in this run: it is shown as it was, nothing is fetched again; but for « Apparaît sur » when the page was left
        // before it was found.
        if (cached != null) {
            if (!cached.appearsDone) findAppearances()
            return
        }
        load()
    }

    fun load() {
        started = true
        _state.value = YtmArtistState(name = name)
        scope.launch {
            // Looked up while the source answers, not after it.
            discographies.prefetch(scope, name)
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    coroutineScope {
                        val songs = async { runCatching { client.artistSongs(name) }.getOrDefault(emptyList()) }
                        val albums = async { runCatching { client.artistAlbums(name) }.getOrDefault(emptyList()) }
                        val more = async { others?.let { runCatching { it.of(name) }.getOrNull() } }
                        // Asked with the page, and not waited for longer than a moment: the lines come with the rows or a little after.
                        val byTitle = async { kotlinx.coroutines.withTimeoutOrNull(3500) { deezerSubtitles(songs.await().take(8)) } ?: emptyMap() }
                        Pair(Triple(songs.await(), albums.await(), byTitle.await()), more.await())
                    }
                }
            }.getOrNull()
            val found = result?.first
            val extra = result?.second
            if (found == null || (found.first.isEmpty() && found.second.isEmpty() && extra?.tracks.isNullOrEmpty() && extra?.albums.isNullOrEmpty())) {
                _state.value = YtmArtistState(loading = false, failed = result == null, name = name)
            } else {
                val (tracks, albums) = merged(found.first.map(YtmLibrary::trackOf), found.second, extra)
                present(tracks, albums, found.third)
            }
        }
    }

    private companion object {
        /** At most this many albums of others are opened to check they credit the artist. */
        const val MAX_APPEARANCE_CANDIDATES = 20
        /** At most this many searches for what MusicBrainz alone lists. */
        const val MAX_APPEARANCE_SEARCHES = 15
        val ASIDE = Regex("\\s*[(\\[].*?[)\\]]")
        val AFTER_DASH = Regex("\\s+-\\s+.*$")
    }
}

/** The artist pages loaded in this run, by name: a page opened again is there at once, without its placeholders. */
internal object ArtistPageCache {
    private val pages = object : LinkedHashMap<String, YtmArtistState>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, YtmArtistState>) = size > 24
    }

    @Synchronized fun get(name: String): YtmArtistState? = pages[name.lowercase()]

    @Synchronized fun put(name: String, state: YtmArtistState) { pages[name.lowercase()] = state }
}

/**
 * The artists the catalogue gives as close to [name], closest first. The catalogue may hold several sheets for one name (an "Adela" with no
 * relations next to the "ADÉLA" that has them): each sheet whose name matches is tried, in the order of the search, and the first with
 * close artists wins. Empty when the catalogue knows none.
 */
internal suspend fun similarArtistsOf(deezer: com.ikko.aura.data.deezer.DeezerClient, name: String): List<SimilarArtist> {
    val key = com.ikko.aura.reco.ArtistNames.primaryKey(name)
    val sheets = runCatching { deezer.searchArtist(name, 8) }.getOrDefault(emptyList())
        .filter { com.ikko.aura.reco.ArtistNames.primaryKey(it.name) == key }
        // Prefer the most followed exact-name sheet first so an obscure homonym never hijacks similar artists.
        .sortedByDescending { it.nbFan }
        .take(3)
    for (sheet in sheets) {
        val raw = runCatching { deezer.getRelatedArtists(sheet.id, 20) }.getOrDefault(emptyList())
            .filter {
                com.ikko.aura.reco.ArtistNames.primaryKey(it.name) != key &&
                    !com.ikko.aura.reco.Eligibility.isJunkArtist(it.name)
            }
        val established = raw.filter { it.nbFan >= 500 }.ifEmpty { raw }
        if (established.isNotEmpty()) return established.map { SimilarArtist(it.name, it.pictureXl) }
    }
    return emptyList()
}
