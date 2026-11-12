package com.ikko.aura.reco

import com.ikko.aura.BuildConfig
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Audio features and tags returned by FreqBlog (`api.freqblog.com`) for one track. */
data class FreqBlogFeatures(
    val bpm: Double?,
    val loudnessDb: Double?,
    val feel: ReccoFeatures?,
    val tags: List<String>,
)

/** HTTP answer from FreqBlog. */
class FreqBlogAnswer(val status: Int, val body: String, val retryAfterSeconds: Long? = null)

/**
 * FreqBlog Music Metadata API (`https://api.freqblog.com/bulk`): resolves BPM, loudness, energy, acousticness,
 * valence, danceability and mood in batches of up to 50 tracks by `(track, artist)` without downloading 30s previews.
 */
@Singleton
class FreqBlogClient(
    private val apiKey: String = BuildConfig.FREQBLOG_KEY,
    private val post: (suspend (String) -> FreqBlogAnswer)? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Inject constructor() : this(BuildConfig.FREQBLOG_KEY, null, System::currentTimeMillis)

    @Volatile private var pausedUntil = 0L

    /** Batch-resolves `(title, artist)` pairs, keyed by [TrackIdentity.key]. */
    suspend fun bulkFeatures(tracks: List<Pair<String, String>>): Map<String, FreqBlogFeatures> {
        if (apiKey.isBlank() || tracks.isEmpty() || clock() < pausedUntil) return emptyMap()
        val unique = tracks.distinctBy { TrackIdentity.key(it.first, it.second) }
        val out = HashMap<String, FreqBlogFeatures>()
        val send: suspend (String) -> FreqBlogAnswer = post ?: { network(it) }
        for (batch in unique.chunked(BATCH_SIZE)) {
            if (clock() < pausedUntil) break
            val payload = JSONArray().apply {
                for ((title, artist) in batch) {
                    put(JSONObject().put("track", title).put("artist", artist))
                }
            }.toString()
            val answer = runCatching { send(payload) }.getOrNull() ?: continue
            if (answer.status == 429) {
                pausedUntil = clock() + (answer.retryAfterSeconds ?: DEFAULT_PAUSE_S) * 1_000L
                break
            }
            if (answer.status !in 200..299) continue
            out.putAll(parseBulk(answer.body, batch))
        }
        return out
    }

    private suspend fun network(jsonBody: String): FreqBlogAnswer = withContext(Dispatchers.IO) {
        com.ikko.aura.net.NetGuard.exchange(
            BULK_ENDPOINT,
            setup = { connection ->
                connection.requestMethod = "POST"
                connection.connectTimeout = 8_000
                connection.readTimeout = 20_000
                connection.doOutput = true
                connection.setRequestProperty("X-Api-Key", apiKey)
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("User-Agent", "Aura/1.0")
                connection.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            },
        ) { connection, code ->
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { s -> ByteArrayOutputStream().also { s.copyTo(it) }.toString(Charsets.UTF_8.name()) }.orEmpty()
            FreqBlogAnswer(code, text, connection.getHeaderField("Retry-After")?.trim()?.toLongOrNull())
        }
    }

    companion object {
        const val BULK_ENDPOINT = "https://api.freqblog.com/bulk"
        const val BATCH_SIZE = 50
        const val DEFAULT_PAUSE_S = 120L

        internal fun parseBulk(body: String, batch: List<Pair<String, String>>): Map<String, FreqBlogFeatures> = runCatching {
            val trimmed = body.trim()
            val array = when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val root = JSONObject(trimmed)
                    root.optJSONArray("results")
                        ?: root.optJSONArray("tracks")
                        ?: root.optJSONArray("data")
                        ?: JSONArray()
                }
                else -> JSONArray()
            }
            val batchKeys = batch.map { TrackIdentity.key(it.first, it.second) }
            val batchKeySet = batchKeys.toHashSet()
            val out = HashMap<String, FreqBlogFeatures>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                if (obj.has("found") && !obj.optBoolean("found", false)) continue
                val item = obj.optJSONObject("result") ?: obj
                if (item.has("error") && !item.has("bpm") && !item.has("energy")) continue
                val features = parseItem(item) ?: continue
                val tName = obj.optString("track")
                    .ifBlank { item.optString("track_name") }
                    .ifBlank { item.optString("track") }
                val aName = obj.optString("artist")
                    .ifBlank { item.optString("artist_name") }
                    .ifBlank { item.optString("artist") }
                val keyFromItem = if (tName.isNotBlank() && aName.isNotBlank()) TrackIdentity.key(tName, aName) else ""
                val key = when {
                    keyFromItem in batchKeySet -> keyFromItem
                    array.length() == batch.size -> batchKeys[i]
                    else -> keyFromItem
                }
                if (key.isNotEmpty()) out[key] = features
            }
            out
        }.getOrDefault(emptyMap())

        internal fun parseItem(j: JSONObject): FreqBlogFeatures? {
            fun num(name: String): Double? = if (j.has(name) && !j.isNull(name)) j.optDouble(name).takeIf { it.isFinite() } else null
            val bpm = num("bpm")?.takeIf { it > 0.0 }
            val loud = num("loudness_db") ?: num("loudness")
            val energy = num("energy")?.coerceIn(0.0, 1.0)
            val acoustic = num("acousticness")?.coerceIn(0.0, 1.0)
            val valence = num("valence")?.coerceIn(0.0, 1.0)
            val dance = num("danceability")?.coerceIn(0.0, 1.0)
            val feel = if (energy != null && acoustic != null && valence != null && dance != null) {
                ReccoFeatures(
                    energy = energy,
                    acousticness = acoustic,
                    valence = valence,
                    danceability = dance,
                    loudness = loud ?: -10.0,
                    tempo = bpm ?: 0.0,
                )
            } else null
            val tags = ArrayList<String>()
            j.optString("mood").trim().lowercase().takeIf { it.isNotEmpty() && it != "null" }?.let { tags += it }
            j.optString("genre").trim().lowercase().takeIf { it.isNotEmpty() && it != "null" }?.let { tags += it }
            j.optJSONObject("mood_vector")?.let { mv ->
                val keys = mv.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (mv.optDouble(k, 0.0) >= 0.35) tags += k.trim().lowercase()
                }
            }
            j.optJSONArray("genres")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i).trim().lowercase().takeIf { it.isNotEmpty() }?.let { tags += it }
                }
            }
            if (bpm == null && feel == null && tags.isEmpty()) return null
            return FreqBlogFeatures(bpm = bpm, loudnessDb = loud, feel = feel, tags = tags.distinct())
        }
    }
}
