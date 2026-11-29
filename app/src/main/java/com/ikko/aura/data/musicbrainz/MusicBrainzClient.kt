package com.ikko.aura.data.musicbrainz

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

data class MusicBrainzArtist(
    val mbid: String,
    val name: String,
    val sortName: String? = null,
    val country: String? = null,
    val disambiguation: String? = null,
    val tags: List<Pair<String, Int>> = emptyList(),
    val aliases: List<String> = emptyList(),
    val score: Int = 0,
)

data class MusicBrainzReleaseGroup(
    val id: String,
    val title: String,
    val primaryType: String? = null,
    val firstReleaseDate: String? = null,
)

/**
 * A release group an artist appears on (credited on one of its tracks): its main [artist] as credited, its types, and the year it
 * first came out (0 when unknown).
 */
data class MusicBrainzAppearance(
    val releaseGroupId: String,
    val title: String,
    val artist: String,
    val primaryType: String?,
    val secondaryTypes: List<String>,
    val year: Int,
)

@Singleton
class MusicBrainzClient(
    private val httpGet: (suspend (String) -> String)? = null,
) {
    @Inject
    constructor() : this(null)

    private val rateMutex = Mutex()
    private var lastRequestTimeMs = 0L

    private val searchCache = ConcurrentHashMap<String, List<MusicBrainzArtist>>()
    private val releaseGroupsCache = ConcurrentHashMap<String, List<MusicBrainzReleaseGroup>>()
    private val recordingsCache = ConcurrentHashMap<String, List<String>>()
    private val appearancesCache = ConcurrentHashMap<String, List<MusicBrainzAppearance>>()

    private suspend fun fetch(urlString: String): String {
        httpGet?.let { return it(urlString) }
        // A kept answer skips the one-per-second queue altogether: MusicBrainz's data hardly ever changes.
        com.ikko.aura.net.NetGuard.fresh(urlString, CACHE_MAX_AGE_MS)?.let { return it }
        return rateMutex.withLock {
            val now = System.currentTimeMillis()
            val elapsed = now - lastRequestTimeMs
            if (elapsed < MIN_INTERVAL_MS) {
                delay(MIN_INTERVAL_MS - elapsed)
            }
            lastRequestTimeMs = System.currentTimeMillis()

            withContext(Dispatchers.IO) {
                val answer = com.ikko.aura.net.NetGuard.get(
                    urlString,
                    maxAgeMs = CACHE_MAX_AGE_MS,
                    headers = mapOf("User-Agent" to USER_AGENT, "Accept" to "application/json"),
                    connectTimeoutMs = 8_000,
                    readTimeoutMs = 12_000,
                )
                if (answer.code !in 200..299) throw Exception("MusicBrainz HTTP ${answer.code}: ${answer.body}")
                answer.body
            }
        }
    }

    suspend fun searchArtist(name: String): List<MusicBrainzArtist> = searchArtistOrNull(name) ?: emptyList()

    /** The same search, but null when MusicBrainz could not be asked (no network, a refusal): "unknown artist" and "could not tell" are not one answer. */
    suspend fun searchArtistOrNull(name: String): List<MusicBrainzArtist>? = runCatching { searchArtistChecked(name) }.getOrNull()

    /** The same search again, which throws what went wrong (the HTTP status, an open breaker) instead of answering as if the artist were unknown. */
    suspend fun searchArtistChecked(name: String): List<MusicBrainzArtist> {
        val clean = name.trim()
        if (clean.isEmpty()) return emptyList()
        val key = clean.lowercase()
        searchCache[key]?.let { return it }

        return run {
            // Use exact phrase query for artist name
            val query = URLEncoder.encode("artist:\"$clean\"", "UTF-8")
            val url = "$BASE_URL/artist/?query=$query&fmt=json&limit=10"
            val text = fetch(url)
            val json = JSONObject(text)
            val artistsArray = json.optJSONArray("artists") ?: JSONArray()
            val result = ArrayList<MusicBrainzArtist>(artistsArray.length())

            for (i in 0 until artistsArray.length()) {
                val item = artistsArray.getJSONObject(i)
                val mbid = item.optString("id")
                val aName = item.optString("name")
                if (mbid.isEmpty() || aName.isEmpty()) continue

                val tagsArr = item.optJSONArray("tags") ?: JSONArray()
                val tags = (0 until tagsArr.length()).map {
                    val t = tagsArr.getJSONObject(it)
                    t.optString("name") to t.optInt("count", 0)
                }

                val aliasesArr = item.optJSONArray("aliases") ?: JSONArray()
                val aliases = (0 until aliasesArr.length()).mapNotNull {
                    aliasesArr.getJSONObject(it).optString("name").takeIf { s -> s.isNotBlank() }
                }

                result += MusicBrainzArtist(
                    mbid = mbid,
                    name = aName,
                    sortName = item.optString("sort-name").takeIf { it.isNotBlank() },
                    country = item.optString("country").takeIf { it.isNotBlank() },
                    disambiguation = item.optString("disambiguation").takeIf { it.isNotBlank() },
                    tags = tags,
                    aliases = aliases,
                    score = item.optInt("score", 0),
                )
            }
            result.also { searchCache[key] = it }
        }
    }

    suspend fun getArtistReleaseGroups(mbid: String): List<MusicBrainzReleaseGroup> {
        val cleanMbid = mbid.trim()
        if (cleanMbid.isEmpty()) return emptyList()
        releaseGroupsCache[cleanMbid]?.let { return it }

        return runCatching {
            // Browsed by pages of 100: the artist's own lookup answers with 25 release groups at most, far short of a long discography.
            val result = ArrayList<MusicBrainzReleaseGroup>()
            var offset = 0
            while (offset < MAX_RELEASE_GROUPS) {
                val json = JSONObject(fetch("$BASE_URL/release-group?artist=$cleanMbid&limit=100&offset=$offset&fmt=json"))
                val rgArray = json.optJSONArray("release-groups") ?: JSONArray()
                for (i in 0 until rgArray.length()) {
                    val rg = rgArray.getJSONObject(i)
                    val id = rg.optString("id")
                    val title = rg.optString("title")
                    if (id.isEmpty() || title.isEmpty()) continue
                    result += MusicBrainzReleaseGroup(
                        id = id,
                        title = title,
                        primaryType = rg.optString("primary-type").takeIf { it.isNotBlank() },
                        firstReleaseDate = rg.optString("first-release-date").takeIf { it.isNotBlank() },
                    )
                }
                val total = json.optInt("release-group-count", 0)
                offset += 100
                if (rgArray.length() < 100 || offset >= total) break
            }
            result.also { releaseGroupsCache[cleanMbid] = it }
        }.getOrDefault(emptyList())
    }

    /** The titles of an artist's recordings, browsed by pages of 100: what a long discography actually contains. */
    suspend fun getArtistRecordings(mbid: String, limit: Int = MAX_RECORDINGS): List<String> {
        val cleanMbid = mbid.trim()
        if (cleanMbid.isEmpty()) return emptyList()
        recordingsCache[cleanMbid]?.let { return it }

        return runCatching {
            val result = ArrayList<String>()
            var offset = 0
            while (offset < limit) {
                val json = JSONObject(fetch("$BASE_URL/recording?artist=$cleanMbid&limit=100&offset=$offset&fmt=json"))
                val arr = json.optJSONArray("recordings") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    arr.getJSONObject(i).optString("title").takeIf { it.isNotBlank() }?.let(result::add)
                }
                val total = json.optInt("recording-count", 0)
                offset += 100
                if (arr.length() < 100 || offset >= total || offset >= limit) break
            }
            result.distinct().also { recordingsCache[cleanMbid] = it }
        }.getOrDefault(emptyList())
    }

    /**
     * The release groups [mbid] appears on as a track artist (the releases browsed by track artist, at most [MAX_APPEARANCE_PAGES] pages
     * of 100), one each: their own and others'. Empty when MusicBrainz does not answer.
     */
    suspend fun getArtistAppearances(mbid: String): List<MusicBrainzAppearance> {
        val cleanMbid = mbid.trim()
        if (cleanMbid.isEmpty()) return emptyList()
        appearancesCache[cleanMbid]?.let { return it }

        return runCatching {
            val byGroup = LinkedHashMap<String, MusicBrainzAppearance>()
            var offset = 0
            for (page in 0 until MAX_APPEARANCE_PAGES) {
                val url = "$BASE_URL/release?track_artist=$cleanMbid&inc=release-groups+artist-credits&limit=100&offset=$offset&fmt=json"
                val json = JSONObject(fetchPatiently(url))
                val releases = json.optJSONArray("releases") ?: JSONArray()
                for (i in 0 until releases.length()) {
                    val release = releases.getJSONObject(i)
                    val group = release.optJSONObject("release-group") ?: continue
                    val id = group.optString("id")
                    val title = group.optString("title").ifBlank { release.optString("title") }
                    if (id.isEmpty() || title.isEmpty()) continue
                    val credits = release.optJSONArray("artist-credit") ?: JSONArray()
                    val artist = buildString {
                        for (c in 0 until credits.length()) {
                            val credit = credits.getJSONObject(c)
                            append(credit.optString("name"))
                            append(credit.optString("joinphrase"))
                        }
                    }.trim()
                    val secondary = group.optJSONArray("secondary-types")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } }.orEmpty()
                    val year = (group.optString("first-release-date").ifBlank { release.optString("date") }).take(4).toIntOrNull() ?: 0
                    // One entry a release group, with the earliest year any of its releases gives.
                    val known = byGroup[id]
                    if (known == null) {
                        byGroup[id] = MusicBrainzAppearance(
                            releaseGroupId = id,
                            title = title,
                            artist = artist,
                            primaryType = group.optString("primary-type").takeIf { it.isNotBlank() },
                            secondaryTypes = secondary,
                            year = year,
                        )
                    } else if (year > 0 && (known.year == 0 || year < known.year)) {
                        byGroup[id] = known.copy(year = year)
                    }
                }
                val total = json.optInt("release-count", 0)
                offset += 100
                if (releases.length() < 100 || offset >= total) break
            }
            byGroup.values.toList().also { appearancesCache[cleanMbid] = it }
        }.getOrDefault(emptyList())
    }

    /**
     * [fetch], asked again after a growing pause when MusicBrainz answers "busy" (a 503 it gives about one request in three, at once,
     * when one address asks often): for what is looked up in the background, where waiting costs nothing.
     */
    private suspend fun fetchPatiently(url: String): String {
        var last: Throwable? = null
        for (pause in BUSY_PAUSES_MS) {
            if (pause > 0) delay(pause)
            try { return fetch(url) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { last = e }
        }
        throw last ?: IllegalStateException("MusicBrainz did not answer")
    }

    private companion object {
        const val BASE_URL = "https://musicbrainz.org/ws/2"
        const val USER_AGENT = "AuraMusicPlayer/1.0.0 ( dooorians15@gmail.com )"
        const val MIN_INTERVAL_MS = 1000L // MusicBrainz limit: 1 request/second
        const val CACHE_MAX_AGE_MS = 7L * 24 * 3600 * 1000
        const val MAX_RELEASE_GROUPS = 500
        const val MAX_RECORDINGS = 500
        const val MAX_APPEARANCE_PAGES = 2
        /** The pauses before each try of [fetchPatiently]: at once, then after 1.5, 3 and 5 seconds. */
        val BUSY_PAUSES_MS = longArrayOf(0L, 1_500L, 3_000L, 5_000L)
    }
}
