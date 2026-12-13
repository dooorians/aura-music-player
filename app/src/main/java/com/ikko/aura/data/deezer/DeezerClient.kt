package com.ikko.aura.data.deezer

import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class DeezerArtistProfile(
    val id: Long,
    val name: String,
    val nbFan: Int = 0,
    val pictureXl: String? = null,
    val tracklistUrl: String? = null,
)

data class DeezerAlbumInfo(
    val id: Long,
    val title: String,
    val recordType: String = "album", // album, single, ep, compile
    val releaseDate: String? = null,
)

/** Authoritative release year and primary genre for an album, fetched once from Deezer and cached on disk. */
data class DeezerAlbumMeta(
    val year: Int = 0,
    val genre: String? = null,
)

/** An album, EP or single of an artist: its type ("album", "ep", "single"), its date ("2024-05-03") and its cover. */
data class DeezerRelease(val id: Long, val title: String, val type: String, val releaseDate: String, val cover: String)

/** An album of a genre's chart, with its cover. */
/** What Deezer states of one song: its tempo (often an octave off, 0 when it has none), its loudness in dB, a 30-second preview. */
data class DeezerTrackFeatures(val bpm: Double, val gainDb: Double?, val previewUrl: String?)

data class DeezerChartAlbum(val id: Long, val title: String, val artist: String, val coverXl: String)

data class DeezerTrackInfo(
    val id: Long,
    val title: String,
    val titleShort: String,
    val artistId: Long,
    val artistName: String,
    val albumId: Long? = null,
    val albumTitle: String? = null,
    val durationSec: Int = 0,
    /** The tempo Deezer states, when it does; 0 means none was given. */
    val bpm: Int = 0,
)

@Singleton
class DeezerClient(
    private val httpGet: (suspend (String) -> String)? = null,
    /** The least time between two requests: Deezer answers 50 per 5 seconds, and past that an error that looks like an empty answer. */
    private val minIntervalMs: Long = MIN_INTERVAL_MS,
    /** How long a refused request waits before it is tried again (it grows with each try). */
    private val retryDelayMs: Long = QUOTA_RETRY_MS,
) {
    @Inject
    constructor() : this(null)

    private val spacing = Mutex()
    private var lastRequestAt = 0L

    private val searchCache = ConcurrentHashMap<String, List<DeezerArtistProfile>>()
    private val albumsCache = ConcurrentHashMap<Long, List<DeezerAlbumInfo>>()
    private val topTracksCache = ConcurrentHashMap<Long, List<DeezerTrackInfo>>()
    private val albumTracksCache = ConcurrentHashMap<Long, List<DeezerTrackInfo>>()
    private val relatedCache = ConcurrentHashMap<Long, List<DeezerArtistProfile>>()
    private val chartCache = ConcurrentHashMap<Int, List<DeezerChartAlbum>>()
    private val coveredAlbumsCache = ConcurrentHashMap<Long, List<DeezerChartAlbum>>()
    private val releasesCache = ConcurrentHashMap<Long, List<DeezerRelease>>()
    private val albumMetaCache = ConcurrentHashMap<String, DeezerAlbumMeta>()

    /**
     * One answer, never an error taken for an answer: requests are spaced out, and Deezer's "quota exceeded" (it comes with HTTP
     * 200 and no data, so it reads as an artist with no albums) is waited out and asked again, then reported as a failure so
     * that nothing is cached from it.
     */
    private suspend fun fetch(urlString: String): String {
        // A kept answer needs no turn in the queue: browsing what was already seen is instant, and free on data.
        if (httpGet == null) com.ikko.aura.net.NetGuard.fresh(urlString, CACHE_MAX_AGE_MS)?.let { return it }
        repeat(QUOTA_TRIES) { attempt ->
            spacing.withLock {
                val wait = minIntervalMs - (System.currentTimeMillis() - lastRequestAt)
                if (wait > 0) delay(wait)
                lastRequestAt = System.currentTimeMillis()
            }
            val text = rawFetch(urlString)
            if (!isQuotaError(text)) return text
            delay(retryDelayMs * (attempt + 1))
        }
        throw Exception("Deezer: quota exceeded")
    }

    private fun isQuotaError(text: String): Boolean {
        if (!text.contains("\"error\"")) return false
        return runCatching { JSONObject(text).optJSONObject("error")?.optInt("code") == QUOTA_CODE }.getOrDefault(false)
    }

    private suspend fun rawFetch(urlString: String): String {
        httpGet?.let { return it(urlString) }
        return withContext(Dispatchers.IO) {
            // A quota refusal comes as a 200 too: it is never kept, or it would read as "no data" for a day.
            val answer = com.ikko.aura.net.NetGuard.get(
                urlString,
                maxAgeMs = CACHE_MAX_AGE_MS,
                headers = mapOf("User-Agent" to USER_AGENT, "Accept" to "application/json"),
                connectTimeoutMs = 8_000,
                readTimeoutMs = 10_000,
                keep = { !isQuotaError(it) },
            )
            if (answer.code !in 200..299) throw Exception("Deezer HTTP ${answer.code}: ${answer.body}")
            answer.body
        }
    }

    /** Any kept copy of [urlString] on disk, whatever its age: used to dress Home at once on cold start while fresh answers are fetched behind it. */
    private fun cachedBody(urlString: String): String? =
        if (httpGet == null) com.ikko.aura.net.NetGuard.cache?.get(urlString)?.body else null

    fun cachedSearchArtist(name: String, limit: Int = 10): List<DeezerArtistProfile> {
        val clean = name.trim()
        if (clean.isEmpty()) return emptyList()
        val key = clean.lowercase()
        searchCache[key]?.let { return it }
        val q = runCatching { URLEncoder.encode(clean, "UTF-8") }.getOrNull() ?: return emptyList()
        val text = cachedBody("$BASE_URL/search/artist?q=$q&limit=$limit") ?: return emptyList()
        return parseArtistSearch(text).also { if (it.isNotEmpty()) searchCache[key] = it }
    }

    private fun parseArtistSearch(text: String): List<DeezerArtistProfile> = runCatching {
        val json = JSONObject(text)
        val data = json.optJSONArray("data") ?: JSONArray()
        val result = ArrayList<DeezerArtistProfile>(data.length())
        for (i in 0 until data.length()) {
            val item = data.getJSONObject(i)
            val id = item.optLong("id")
            val aName = item.optString("name")
            if (id <= 0 || aName.isBlank()) continue
            val pic = item.optString("picture_xl").ifEmpty {
                item.optString("picture_big").ifEmpty { item.optString("picture_medium") }
            }.takeIf { it.isNotBlank() && !it.contains("/artist//") }
            result += DeezerArtistProfile(
                id = id,
                name = aName,
                nbFan = item.optInt("nb_fan", 0),
                pictureXl = pic,
                tracklistUrl = item.optString("tracklist").takeIf { it.isNotBlank() },
            )
        }
        result
    }.getOrDefault(emptyList())

    suspend fun searchArtist(name: String, limit: Int = 10): List<DeezerArtistProfile> {
        val clean = name.trim()
        if (clean.isEmpty()) return emptyList()
        val key = clean.lowercase()
        searchCache[key]?.let { return it }

        return runCatching {
            val q = URLEncoder.encode(clean, "UTF-8")
            val url = "$BASE_URL/search/artist?q=$q&limit=$limit"
            val text = fetch(url)
            parseArtistSearch(text).also { searchCache[key] = it }
        }.getOrDefault(emptyList())
    }

    fun cachedChartAlbums(genreId: Int, limit: Int = 40): List<DeezerChartAlbum> {
        chartCache[genreId]?.let { return it }
        val text = cachedBody("$BASE_URL/chart/$genreId/albums?limit=$limit") ?: return emptyList()
        return parseChartAlbums(text).also { if (it.isNotEmpty()) chartCache[genreId] = it }
    }

    private fun parseChartAlbums(text: String): List<DeezerChartAlbum> = runCatching {
        val json = JSONObject(text)
        val data = json.optJSONArray("data") ?: JSONArray()
        val out = ArrayList<DeezerChartAlbum>(data.length())
        for (i in 0 until data.length()) {
            val item = data.getJSONObject(i)
            val id = item.optLong("id")
            val title = item.optString("title")
            val artist = item.optJSONObject("artist")?.optString("name").orEmpty()
            val cover = item.optString("cover_xl").ifEmpty { item.optString("cover_big") }
            if (id <= 0 || title.isBlank() || artist.isBlank() || cover.isBlank() || item.optString("record_type") == "compile") continue
            out += DeezerChartAlbum(id, title, artist, cover)
        }
        out
    }.getOrDefault(emptyList())

    /** The albums most listened to in a Deezer genre (152 is rock, 116 rap, 129 jazz…), with their covers; empty when it does not answer. */
    suspend fun chartAlbums(genreId: Int, limit: Int = 40): List<DeezerChartAlbum> {
        chartCache[genreId]?.let { return it }
        return runCatching {
            parseChartAlbums(fetch("$BASE_URL/chart/$genreId/albums?limit=$limit"))
                .also { if (it.isNotEmpty()) chartCache[genreId] = it }
        }.getOrDefault(emptyList())
    }

    suspend fun getArtist(artistId: Long): DeezerArtistProfile? {
        if (artistId <= 0) return null
        return runCatching {
            val url = "$BASE_URL/artist/$artistId"
            val text = fetch(url)
            val item = JSONObject(text)
            val id = item.optLong("id")
            val aName = item.optString("name")
            if (id <= 0 || aName.isBlank()) return null

            val pic = item.optString("picture_xl").ifEmpty {
                item.optString("picture_big").ifEmpty { item.optString("picture_medium") }
            }.takeIf { it.isNotBlank() && !it.contains("/artist//") }

            DeezerArtistProfile(
                id = id,
                name = aName,
                nbFan = item.optInt("nb_fan", 0),
                pictureXl = pic,
                tracklistUrl = item.optString("tracklist").takeIf { it.isNotBlank() },
            )
        }.getOrNull()
    }

    suspend fun getArtistAlbums(artistId: Long, limit: Int = 100): List<DeezerAlbumInfo> {
        if (artistId <= 0) return emptyList()
        albumsCache[artistId]?.let { return it }

        return runCatching {
            val url = "$BASE_URL/artist/$artistId/albums?limit=$limit"
            val text = fetch(url)
            val json = JSONObject(text)
            val data = json.optJSONArray("data") ?: JSONArray()
            val result = ArrayList<DeezerAlbumInfo>(data.length())

            for (i in 0 until data.length()) {
                val item = data.getJSONObject(i)
                val id = item.optLong("id")
                val title = item.optString("title")
                if (id <= 0 || title.isBlank()) continue

                result += DeezerAlbumInfo(
                    id = id,
                    title = title,
                    recordType = item.optString("record_type", "album"),
                    releaseDate = item.optString("release_date").takeIf { it.isNotBlank() },
                )
            }
            result.also { albumsCache[artistId] = it }
        }.getOrDefault(emptyList())
    }

    fun cachedArtistAlbumsWithCovers(artistId: Long, artistName: String, limit: Int = 24): List<DeezerChartAlbum> {
        if (artistId <= 0) return emptyList()
        coveredAlbumsCache[artistId]?.let { return it }
        val text = cachedBody("$BASE_URL/artist/$artistId/albums?limit=$limit") ?: return emptyList()
        return parseArtistAlbumsWithCovers(text, artistName).also { if (it.isNotEmpty()) coveredAlbumsCache[artistId] = it }
    }

    private fun parseArtistAlbumsWithCovers(text: String, artistName: String): List<DeezerChartAlbum> = runCatching {
        val json = JSONObject(text)
        val data = json.optJSONArray("data") ?: JSONArray()
        val out = ArrayList<Pair<String, DeezerChartAlbum>>(data.length())
        for (i in 0 until data.length()) {
            val item = data.getJSONObject(i)
            val id = item.optLong("id")
            val title = item.optString("title")
            val cover = item.optString("cover_xl").ifEmpty { item.optString("cover_big") }
            val type = item.optString("record_type", "album")
            if (id <= 0 || title.isBlank() || cover.isBlank() || (type != "album" && type != "ep")) continue
            out += item.optString("release_date") to DeezerChartAlbum(id, title, artistName, cover)
        }
        out.sortedByDescending { it.first }.map { it.second }
    }.getOrDefault(emptyList())

    /** An artist's albums and EPs, each with its cover (no compilation, no single), the most recent first; empty when Deezer does not answer. */
    suspend fun artistAlbumsWithCovers(artistId: Long, artistName: String, limit: Int = 24): List<DeezerChartAlbum> {
        if (artistId <= 0) return emptyList()
        coveredAlbumsCache[artistId]?.let { return it }
        return runCatching {
            parseArtistAlbumsWithCovers(fetch("$BASE_URL/artist/$artistId/albums?limit=$limit"), artistName)
                .also { if (it.isNotEmpty()) coveredAlbumsCache[artistId] = it }
        }.getOrDefault(emptyList())
    }

    /** Everything an artist released, albums, EPs and singles (no compilation), the most recent first, with date and cover; empty when Deezer does not answer. */
    suspend fun artistReleases(artistId: Long, limit: Int = 100): List<DeezerRelease> {
        if (artistId <= 0) return emptyList()
        releasesCache[artistId]?.let { return it }
        return runCatching {
            val data = JSONObject(fetch("$BASE_URL/artist/$artistId/albums?limit=$limit")).optJSONArray("data") ?: JSONArray()
            val out = ArrayList<DeezerRelease>(data.length())
            for (i in 0 until data.length()) {
                val item = data.getJSONObject(i)
                val id = item.optLong("id")
                val title = item.optString("title")
                val type = item.optString("record_type", "album")
                val cover = item.optString("cover_xl").ifEmpty { item.optString("cover_big") }
                if (id <= 0 || title.isBlank() || (type != "album" && type != "ep" && type != "single")) continue
                out += DeezerRelease(id, title, type, item.optString("release_date"), cover)
            }
            out.sortedByDescending { it.releaseDate }.also { if (it.isNotEmpty()) releasesCache[artistId] = it }
        }.getOrDefault(emptyList())
    }

    suspend fun getArtistTopTracks(artistId: Long, limit: Int = 100): List<DeezerTrackInfo> {
        if (artistId <= 0) return emptyList()
        topTracksCache[artistId]?.let { return it }

        return runCatching {
            val url = "$BASE_URL/artist/$artistId/top?limit=$limit"
            val text = fetch(url)
            val json = JSONObject(text)
            val data = json.optJSONArray("data") ?: JSONArray()
            val result = ArrayList<DeezerTrackInfo>(data.length())

            for (i in 0 until data.length()) {
                val item = data.getJSONObject(i)
                val id = item.optLong("id")
                val title = item.optString("title")
                if (id <= 0 || title.isBlank()) continue

                val artistObj = item.optJSONObject("artist")
                val aId = artistObj?.optLong("id") ?: artistId
                val aName = artistObj?.optString("name").orEmpty()
                val albumObj = item.optJSONObject("album")

                result += DeezerTrackInfo(
                    id = id,
                    title = title,
                    titleShort = item.optString("title_short", title),
                    artistId = aId,
                    artistName = aName,
                    albumId = albumObj?.optLong("id"),
                    albumTitle = albumObj?.optString("title"),
                    durationSec = item.optInt("duration", 0),
                    bpm = item.optInt("bpm", 0),
                )
            }
            result.also { topTracksCache[artistId] = it }
        }.getOrDefault(emptyList())
    }

    suspend fun getAlbumTracks(albumId: Long): List<DeezerTrackInfo> {
        if (albumId <= 0) return emptyList()
        albumTracksCache[albumId]?.let { return it }

        return runCatching {
            val url = "$BASE_URL/album/$albumId/tracks?limit=100"
            val text = fetch(url)
            val json = JSONObject(text)
            val data = json.optJSONArray("data") ?: JSONArray()
            val result = ArrayList<DeezerTrackInfo>(data.length())

            for (i in 0 until data.length()) {
                val item = data.getJSONObject(i)
                val id = item.optLong("id")
                val title = item.optString("title")
                if (id <= 0 || title.isBlank()) continue

                val artistObj = item.optJSONObject("artist")

                result += DeezerTrackInfo(
                    id = id,
                    title = title,
                    titleShort = item.optString("title_short", title),
                    artistId = artistObj?.optLong("id") ?: 0L,
                    artistName = artistObj?.optString("name").orEmpty(),
                    albumId = albumId,
                    durationSec = item.optInt("duration", 0),
                    bpm = item.optInt("bpm", 0),
                )
            }
            result.also { albumTracksCache[albumId] = it }
        }.getOrDefault(emptyList())
    }

    private val featuresCache = ConcurrentHashMap<String, DeezerTrackFeatures>()
    private val featuresMissing: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * The tempo and loudness Deezer states for the song [title] by [artist]: the search result whose title and artist are the same, then the song's own
     * page (the search result has neither). Null when Deezer does not have it; throws when it could not be asked, so that a failure is not taken for "none".
     */
    suspend fun trackFeatures(title: String, artist: String): DeezerTrackFeatures? {
        val wantedTitle = com.ikko.aura.reco.TrackIdentity.titleKey(title)
        val wantedArtist = com.ikko.aura.reco.ArtistNames.primaryKey(artist)
        if (wantedTitle.isEmpty() || wantedArtist.isEmpty()) return null
        val key = wantedArtist + "\u0001" + wantedTitle
        featuresCache[key]?.let { return it }
        if (key in featuresMissing) return null
        val q = URLEncoder.encode("$artist $title", "UTF-8")
        val data = JSONObject(fetch("$BASE_URL/search/track?q=$q&limit=6")).optJSONArray("data") ?: JSONArray()
        var id = 0L
        for (i in 0 until data.length()) {
            val item = data.getJSONObject(i)
            val name = item.optString("title")
            val sameTitle = com.ikko.aura.reco.TrackIdentity.titleKey(name) == wantedTitle ||
                com.ikko.aura.reco.TrackIdentity.titleKey(item.optString("title_short", name)) == wantedTitle
            val by = item.optJSONObject("artist")?.optString("name").orEmpty()
            if (sameTitle && com.ikko.aura.reco.ArtistNames.compatible(com.ikko.aura.reco.ArtistNames.primaryKey(by), wantedArtist)) { id = item.optLong("id"); break }
        }
        if (id <= 0L) { featuresMissing += key; return null }
        val page = JSONObject(fetch("$BASE_URL/track/$id"))
        val gain = if (page.has("gain") && !page.isNull("gain")) page.optDouble("gain") else null
        return DeezerTrackFeatures(page.optDouble("bpm", 0.0), gain, page.optString("preview").ifBlank { null }).also { featuresCache[key] = it }
    }

    /** The title of the album Deezer puts a song of [artist] on, found by a search of the song; null when it finds none. */
    suspend fun songAlbumOf(title: String, artist: String): String? = runCatching {
        val q = URLEncoder.encode("artist:\"${artist.trim()}\" track:\"${title.trim()}\"", "UTF-8")
        val data = JSONObject(fetch("$BASE_URL/search?q=$q&limit=3")).optJSONArray("data") ?: return@runCatching null
        (0 until data.length()).firstNotNullOfOrNull { i ->
            data.getJSONObject(i).optJSONObject("album")?.optString("title")?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    suspend fun getRelatedArtists(artistId: Long, limit: Int = 30): List<DeezerArtistProfile> {
        if (artistId <= 0) return emptyList()
        relatedCache[artistId]?.let { return it }

        return runCatching {
            val url = "$BASE_URL/artist/$artistId/related?limit=$limit"
            val text = fetch(url)
            val json = JSONObject(text)
            val data = json.optJSONArray("data") ?: JSONArray()
            val result = ArrayList<DeezerArtistProfile>(data.length())

            for (i in 0 until data.length()) {
                val item = data.getJSONObject(i)
                val id = item.optLong("id")
                val aName = item.optString("name")
                if (id <= 0 || aName.isBlank()) continue

                val pic = item.optString("picture_xl").ifEmpty {
                    item.optString("picture_big").ifEmpty { item.optString("picture_medium") }
                }.takeIf { it.isNotBlank() && !it.contains("/artist//") }

                result += DeezerArtistProfile(
                    id = id,
                    name = aName,
                    nbFan = item.optInt("nb_fan", 0),
                    pictureXl = pic,
                    tracklistUrl = item.optString("tracklist").takeIf { it.isNotBlank() },
                )
            }
            result.also { relatedCache[artistId] = it }
        }.getOrDefault(emptyList())
    }

    /**
     * Resolves an album's authoritative release year and primary genre via Deezer's album search + detail endpoint.
     * Cached in memory and on disk (via NetGuard) so repeated opens are instant and free on data.
     */
    suspend fun albumMeta(artist: String, title: String): DeezerAlbumMeta? {
        val cleanArtist = artist.trim()
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return null
        val cacheKey = "${cleanArtist.lowercase()}|${cleanTitle.lowercase()}"
        albumMetaCache[cacheKey]?.let { return it }

        return runCatching {
            val queryStr = if (cleanArtist.isNotEmpty()) {
                "artist:\"$cleanArtist\" album:\"$cleanTitle\""
            } else {
                cleanTitle
            }
            val encoded = URLEncoder.encode(queryStr, "UTF-8")
            val searchJson = JSONObject(fetch("$BASE_URL/search/album?q=$encoded&limit=5"))
            var data = searchJson.optJSONArray("data")
            if ((data == null || data.length() == 0) && cleanArtist.isNotEmpty()) {
                val loose = URLEncoder.encode("$cleanArtist $cleanTitle", "UTF-8")
                data = JSONObject(fetch("$BASE_URL/search/album?q=$loose&limit=5")).optJSONArray("data")
            }
            if (data == null || data.length() == 0) return@runCatching null

            val wantedTitle = cleanTitle.lowercase()
            val wantedArtist = cleanArtist.lowercase()
            var bestId = 0L
            var bestScore = Int.MIN_VALUE
            for (i in 0 until data.length()) {
                val item = data.getJSONObject(i)
                val id = item.optLong("id")
                if (id <= 0L) continue
                val t = item.optString("title").trim().lowercase()
                val a = item.optJSONObject("artist")?.optString("name")?.trim()?.lowercase().orEmpty()
                var score = 0
                if (t == wantedTitle) score += 10
                else if (t.contains(wantedTitle) || wantedTitle.contains(t)) score += 5
                if (wantedArtist.isNotEmpty()) {
                    if (a == wantedArtist) score += 10
                    else if (a.contains(wantedArtist) || wantedArtist.contains(a)) score += 5
                }
                if (score > bestScore) {
                    bestScore = score
                    bestId = id
                }
            }
            if (bestId <= 0L || bestScore < 5) return@runCatching null

            val detail = JSONObject(fetch("$BASE_URL/album/$bestId"))
            val year = detail.optString("release_date").take(4).toIntOrNull()?.takeIf { it in 1900..2035 } ?: 0
            val genresArr = detail.optJSONObject("genres")?.optJSONArray("data")
            var genre: String? = null
            if (genresArr != null) {
                for (i in 0 until genresArr.length()) {
                    val g = genresArr.getJSONObject(i).optString("name").trim()
                    if (g.isNotEmpty() && !isUmbrellaGenre(g)) {
                        genre = g
                        break
                    }
                }
            }
            if (year == 0 && genre == null) return@runCatching null
            DeezerAlbumMeta(year = year, genre = genre).also { albumMetaCache[cacheKey] = it }
        }.getOrNull()
    }

    companion object {
        private const val BASE_URL = "https://api.deezer.com"
        private const val MIN_INTERVAL_MS = 110L
        private const val QUOTA_RETRY_MS = 1_200L
        private const val QUOTA_TRIES = 3
        /** A Deezer answer is reused for a day without asking again: catalogues and charts move slower than that. */
        private const val CACHE_MAX_AGE_MS = 24L * 3600 * 1000
        private const val QUOTA_CODE = 4
        private const val USER_AGENT = "AuraMusicPlayer/1.0.0 ( dooorians15@gmail.com )"

        private val UMBRELLA_GENRES = setOf(
            "all", "tous", "music", "musique", "various", "other", "autre",
            "asian music", "musique asiatique", "international", "world", "world music",
            "musiques du monde", "films/games", "films/jeux vidéo",
        )

        fun isUmbrellaGenre(raw: String?): Boolean =
            raw.isNullOrBlank() || raw.trim().lowercase() in UMBRELLA_GENRES
    }
}
