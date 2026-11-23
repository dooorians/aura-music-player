package com.ikko.aura.listenbrainz

import com.ikko.aura.data.cache.InsightCache
import com.ikko.aura.data.cache.RemoteCacheDao
import com.ikko.aura.data.musicbrainz.MusicBrainzArtist
import com.ikko.aura.data.musicbrainz.MusicBrainzClient
import com.ikko.aura.reco.ArtistInsight
import com.ikko.aura.reco.ArtistNames
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The account's own listening, for the first fill of the profile. */
class ScrobbleProfile(
    val topArtists: List<Pair<String, Int>>,
    val topTracks: List<Triple<String, String, Int>>,
    val lovedTracks: List<Pair<String, String>>,
)

/**
 * What the app knows about artists and about the listener, from ListenBrainz and MusicBrainz (both MetaBrainz, both free) in the place of
 * Last.fm: the artists' tags and their identifiers come from MusicBrainz (which holds the one-request-a-second queue and the disk cache),
 * the artists close to one, the best-known songs of one and the listener's own stats from ListenBrainz.
 *
 * Every answer is kept two weeks in the database, like the Last.fm ones were. A call that could not be made (no network, a refusal) is not
 * an answer and is not kept: it returns null, and is asked again later.
 */
@Singleton
class ListenBrainzInsight @Inject constructor(
    private val listenBrainz: ListenBrainz,
    private val musicBrainz: MusicBrainzClient,
    remoteCache: RemoteCacheDao,
) : ArtistInsight {
    private val insights = InsightCache(dao = remoteCache, namespace = "lb:", ttlMs = INSIGHT_TTL_MS)
    private val backoff = com.ikko.aura.util.Backoff()

    /** An answer kept on the device: what is known of an artist hardly changes, so it is asked about once in two weeks. */
    private suspend fun cached(kind: String, name: String, ask: suspend () -> List<String>): List<String>? {
        val key = kind + ":" + name.lowercase().trim()
        insights.get(key)?.let { return it }
        return try {
            ask().also {
                insights.put(key, it)
                android.util.Log.i("LbInsight", "$kind \"${name.trim()}\": ${it.size} found")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("LbInsight", "$kind \"${name.trim()}\": could not tell (${e.message})")
            null
        }
    }

    private val noiseTags = setOf(
        "seen live", "male vocalists", "female vocalists", "vocalists", "favorites", "favourites", "favourite",
        "under 2000 listeners", "all", "spotify", "love", "awesome", "good", "cool", "my top artists",
    )

    /** The match MusicBrainz is sure of: the one of the name asked (accents and case aside), else one it scores very high. */
    private fun best(name: String, hits: List<MusicBrainzArtist>): MusicBrainzArtist? {
        val want = ArtistNames.key(name)
        return hits.firstOrNull { it.score >= 90 && ArtistNames.key(it.name) == want } ?: hits.firstOrNull { it.score >= 95 }
    }

    private suspend fun artistOf(name: String): MusicBrainzArtist? {
        val asked = ArtistNames.askName(name)
        return best(asked, musicBrainz.searchArtistChecked(asked))
    }

    override suspend fun tags(name: String): List<String>? = cached("tags_v3", ArtistNames.askName(name)) {
        val self = ArtistNames.askName(name).trim().lowercase()
        artistOf(name)?.tags.orEmpty()
            .sortedByDescending { it.second }
            .map { it.first.trim() }
            .filter { t -> t.isNotEmpty() && t.lowercase() != self && t.lowercase() !in noiseTags }
            .take(5)
    }

    /** Every artist's tags already kept on the device, read in one database query for instant Home startup. */
    suspend fun cachedTagsMap(): Map<String, List<String>> = insights.getAll("tags_v3:")

    /** The identifier kept for [name]: null when it could not be asked, empty when MusicBrainz does not know the artist, else the one identifier. */
    private suspend fun mbidKept(name: String): List<String>? = cached("mbid_v1", ArtistNames.askName(name)) {
        listOfNotNull(artistOf(name)?.mbid)
    }

    override suspend fun mbid(name: String): String? = mbidKept(name)?.firstOrNull()

    override suspend fun similar(name: String): List<String>? = similarScored(name)?.map { it.first }

    /** Artists close to [name] with how close, 0..1 (the closest is 1): kept with the same care as the tags. */
    suspend fun similarScored(name: String): List<Pair<String, Double>>? = cached("simscore_v3", ArtistNames.askName(name)) {
        // Not asked is not "unknown": it is raised, so that nothing is kept as an answer.
        val id = (mbidKept(name) ?: throw java.io.IOException("the artist's identifier could not be found")).firstOrNull() ?: return@cached emptyList()
        val (status, body) = get("$LABS/similar-artists/json?artist_mbids=$id&algorithm=$SIMILAR_ALGORITHM", withToken = false, maxAgeMs = INSIGHT_TTL_MS)
        if (status !in 200..299) throw java.io.IOException("ListenBrainz answered $status")
        val arr = jsonArray(body)
        val self = ArtistNames.key(ArtistNames.askName(name))
        val rows = (0 until arr.length()).map { arr.getJSONObject(it) }
            .map { it.optString("name") to it.optDouble("score", 0.0) }
            .filter { (n, _) -> n.isNotBlank() && ArtistNames.key(n) != self }
        val top = rows.maxOfOrNull { it.second }?.takeIf { it > 0.0 } ?: 1.0
        rows.take(60).map { (n, score) -> n + "\u0002" + (score / top).coerceIn(0.0, 1.0) }
    }?.mapNotNull { row -> row.split('\u0002').let { p -> p.getOrNull(1)?.toDoubleOrNull()?.let { p[0] to it } } }

    /** The artist's most played songs on ListenBrainz, by their titles (kept 14 days). Asked with the token: null when not connected. */
    override suspend fun topTracks(name: String): List<String>? {
        if (listenBrainz.authorization() == null) return null
        return cached("toptracks_v3", ArtistNames.askName(name)) {
            val id = (mbidKept(name) ?: throw java.io.IOException("the artist's identifier could not be found")).firstOrNull() ?: return@cached emptyList()
            val (status, body) = get("$API/popularity/top-recordings-for-artist/$id", withToken = true, maxAgeMs = INSIGHT_TTL_MS)
            if (status !in 200..299) throw java.io.IOException("ListenBrainz answered $status")
            val arr = jsonArray(body)
            (0 until arr.length()).map { arr.getJSONObject(it).optString("recording_name") }
                .filter { it.isNotBlank() }
                .filterNot { com.ikko.aura.reco.authority.CompilationTitles.matches(it) }
                .take(40)
        }
    }

    // What listeners said of one song has no free source (MusicBrainz's recordings are almost never tagged): nothing is claimed.
    override suspend fun trackTags(title: String, artist: String): List<String>? = null

    /** What the connected account plays most (the last six months, then all of it), kept in memory for a few hours. */
    override suspend fun listenerTopArtists(): List<String> {
        val user = listenBrainz.user.value ?: return emptyList()
        return runCatching {
            (topArtists(user, "half_yearly", 40) + topArtists(user, "all_time", 25)).map { it.first }.distinct()
        }.getOrDefault(emptyList())
    }

    private suspend fun topArtists(user: String, range: String, count: Int): List<Pair<String, Int>> {
        val (status, body) = get("$API/stats/user/${enc(user)}/artists?range=$range&count=$count", withToken = true, maxAgeMs = STATS_TTL_MS)
        // 204: the stats of this account are not made yet.
        if (status !in 200..299 || body.isBlank()) return emptyList()
        val arr = JSONObject(body).optJSONObject("payload")?.optJSONArray("artists") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { it.optString("artist_name").isNotBlank() }
            .map { it.getString("artist_name") to it.optInt("listen_count", 0) }
    }

    /** The account's own listening, for the first fill of the profile: null when not connected or when nothing can be read yet. */
    suspend fun scrobbleProfile(): ScrobbleProfile? {
        val user = listenBrainz.user.value ?: return null
        return withContext(Dispatchers.IO) {
            com.ikko.aura.util.runCatchingCancellable {
                val artists = topArtists(user, "all_time", 100)
                val tracks = run {
                    val (status, body) = get("$API/stats/user/${enc(user)}/recordings?range=all_time&count=300", withToken = true, maxAgeMs = STATS_TTL_MS)
                    val arr = if (status in 200..299 && body.isNotBlank()) JSONObject(body).optJSONObject("payload")?.optJSONArray("recordings") else null
                    (0 until (arr?.length() ?: 0)).map { arr!!.getJSONObject(it) }
                        .filter { it.optString("track_name").isNotBlank() && it.optString("artist_name").isNotBlank() }
                        .map { Triple(it.getString("track_name"), it.getString("artist_name"), it.optInt("listen_count", 0)) }
                }
                val loved = ArrayList<Pair<String, String>>()
                var offset = 0
                while (offset < 300) {
                    val (status, body) = get("$API/feedback/user/${enc(user)}/get-feedback?score=1&count=100&offset=$offset&metadata=true", withToken = true, maxAgeMs = STATS_TTL_MS)
                    if (status !in 200..299 || body.isBlank()) break
                    val arr = JSONObject(body).optJSONArray("feedback") ?: break
                    for (i in 0 until arr.length()) {
                        val meta = arr.getJSONObject(i).optJSONObject("track_metadata") ?: continue
                        val title = meta.optString("track_name"); val artist = meta.optString("artist_name")
                        if (title.isNotBlank() && artist.isNotBlank()) loved += title to artist
                    }
                    if (arr.length() < 100) break
                    offset += 100
                }
                if (artists.isEmpty() && tracks.isEmpty() && loved.isEmpty()) null else ScrobbleProfile(artists, tracks, loved)
            }.getOrNull()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** A list of objects, or a reason: a page of HTML (a proxy, an error page) is not data. */
    private fun jsonArray(body: String): JSONArray =
        runCatching { JSONArray(body) }.getOrElse { throw java.io.IOException("not data: " + body.trim().take(60)) }

    /** One GET, kept on the disk for [maxAgeMs]; paused after ListenBrainz said "not now". The status and the body. */
    private suspend fun get(url: String, withToken: Boolean, maxAgeMs: Long): Pair<Int, String> = withContext(Dispatchers.IO) {
        if (!backoff.allows()) throw java.io.IOException("ListenBrainz paused for ${backoff.remainingMs() / 1000}s")
        val headers = mutableMapOf("User-Agent" to USER_AGENT, "Accept" to "application/json")
        if (withToken) listenBrainz.authorization()?.let { headers["Authorization"] = it }
        val answer = try {
            com.ikko.aura.net.NetGuard.get(url, maxAgeMs = maxAgeMs, headers = headers, connectTimeoutMs = 8_000, readTimeoutMs = 12_000)
        } catch (e: java.io.IOException) {
            backoff.onFailure()
            throw e
        }
        when {
            answer.code == 429 -> backoff.onFailure(RATE_LIMIT_PAUSE_MS)
            answer.code >= 500 -> backoff.onFailure()
            else -> backoff.onSuccess()
        }
        answer.code to answer.body
    }

    private companion object {
        const val API = "https://api.listenbrainz.org/1"
        const val LABS = "https://labs.api.listenbrainz.org"
        /** The recipe of the similar-artists lists on ListenBrainz Labs: its name changes when they remake the data, then this one has to follow. */
        const val SIMILAR_ALGORITHM = "session_based_days_9000_session_300_contribution_5_threshold_15_limit_50_skip_30"
        const val USER_AGENT = "Wisp/1.0"
        const val INSIGHT_TTL_MS = 14L * 24 * 3600 * 1000
        const val STATS_TTL_MS = 6L * 3600 * 1000
        const val RATE_LIMIT_PAUSE_MS = 60_000L
    }
}
