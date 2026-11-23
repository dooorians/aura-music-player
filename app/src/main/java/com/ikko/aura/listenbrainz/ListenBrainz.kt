package com.ikko.aura.listenbrainz

import android.content.Context
import com.ikko.aura.data.model.Track
import com.ikko.aura.lastfm.LastFmRules
import com.ikko.aura.lastfm.ScrobbleFlushWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** What ListenBrainz is sent, apart from the network. */
object ListenBrainzRules {
    /** The `track_metadata` of one listen: the names, and which player sent it. */
    fun metadata(artist: String, title: String, album: String, durationMs: Long): JSONObject {
        val info = JSONObject().put("media_player", "Wisp").put("submission_client", "Wisp")
        if (durationMs > 0) info.put("duration_ms", durationMs)
        val metadata = JSONObject().put("artist_name", artist).put("track_name", title)
        if (album.isNotBlank()) metadata.put("release_name", album)
        return metadata.put("additional_info", info)
    }

    /** The song that has just begun: shown as playing, kept nowhere. */
    fun playingNow(artist: String, title: String, album: String, durationMs: Long): JSONObject =
        JSONObject().put("listen_type", "playing_now")
            .put("payload", JSONArray().put(JSONObject().put("track_metadata", metadata(artist, title, album, durationMs))))

    /** Listens kept on the device (`artist`, `track`, `album`, `duration` in ms, `timestamp` in seconds), sent together. */
    fun importBody(items: List<JSONObject>): JSONObject {
        val payload = JSONArray()
        items.forEach { item ->
            payload.put(
                JSONObject().put("listened_at", item.getLong("timestamp"))
                    .put("track_metadata", metadata(item.getString("artist"), item.getString("track"), item.optString("album"), item.optLong("duration"))),
            )
        }
        return JSONObject().put("listen_type", "import").put("payload", payload)
    }
}

/**
 * ListenBrainz scrobbling, the same as [com.ikko.aura.lastfm.LastFm]'s and automatic once connected: the song playing is announced,
 * and each one heard enough is sent when it is left. What could not be sent (no network) is kept on the device and sent later.
 *
 * The listener's token (from listenbrainz.org/settings) is typed once and kept on the device only. There is no key of the app's own,
 * and nothing to pay for.
 */
@Singleton
class ListenBrainz @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val prefs = context.getSharedPreferences("listenbrainz", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sending = Mutex()
    private val backoff = com.ikko.aura.util.Backoff()

    private val _user = MutableStateFlow(prefs.getString("user", null))
    /** The connected account's name, null when not connected. */
    val user: StateFlow<String?> = _user.asStateFlow()

    private val _pending = MutableStateFlow(queue().length())
    /** How many listens wait to be sent. */
    val pending: StateFlow<Int> = _pending.asStateFlow()

    private val _enabled = MutableStateFlow(prefs.getBoolean("enabled", true))
    /** Whether listens are sent. Off, the token stays kept but nothing is announced or queued; what already waits is sent once it is on again. */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean("enabled", on).apply()
        _enabled.value = on
        if (on) scope.launch { flushPending() }
    }

    private val token: String? get() = prefs.getString("token", null)

    /** The `Authorization` header's value, for the reads ListenBrainz now keeps for tokens; null when not connected. */
    fun authorization(): String? = token?.let { "Token $it" }

    /** Checks the token with ListenBrainz and keeps it with the account's name. The failure carries a reason to show. */
    suspend fun connect(rawToken: String): Result<String> = withContext(Dispatchers.IO) {
        val clean = rawToken.trim()
        com.ikko.aura.util.runCatchingCancellable {
            if (clean.isEmpty()) throw IllegalArgumentException("Jeton vide")
            val (status, text) = request("GET", "validate-token", clean, null)
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (status !in 200..299 || json == null) throw IllegalStateException("ListenBrainz a répondu $status")
            if (!json.optBoolean("valid")) throw IllegalStateException("Jeton refusé par ListenBrainz")
            val name = json.optString("user_name")
            // Connecting an account is asking for its listens to be sent: it is on again.
            prefs.edit().putString("token", clean).putString("user", name).putBoolean("enabled", true).apply()
            _user.value = name
            _enabled.value = true
            name
        }.also { if (it.isSuccess) scope.launch { flushPending() } }
            .recoverCatching { throw Exception(if (it is java.io.IOException) "Pas de réseau" else it.message) }
    }

    fun logout() {
        prefs.edit().remove("token").remove("user").remove("pending").apply()
        _user.value = null
        _pending.value = 0
    }

    /** The song that has just begun. */
    fun nowPlaying(track: Track) {
        val token = token ?: return
        if (!_enabled.value || track.artist.isBlank() || track.title.isBlank()) return
        scope.launch {
            runCatching {
                if (backoff.allows()) request("POST", "submit-listens", token, ListenBrainzRules.playingNow(track.artist, track.title, track.album, track.durationMs))
            }
        }
    }

    /** A song has been left after [playedMs]: it is a listen if it was heard enough (the rule of Last.fm's scrobbles). */
    fun songLeft(track: Track, playedMs: Long, durationMs: Long, startedAtMs: Long) {
        if (token == null || !_enabled.value) {
            android.util.Log.i("LbScrobble", "left \"${track.title}\": not sent (${if (token == null) "no token" else "switched off"})")
            return
        }
        val duration = if (durationMs > 0) durationMs else track.durationMs
        if (!LastFmRules.counts(playedMs, duration) || track.artist.isBlank() || track.title.isBlank()) {
            android.util.Log.i("LbScrobble", "left \"${track.title}\": not a listen (played ${playedMs / 1000}s of ${duration / 1000}s)")
            return
        }
        android.util.Log.i("LbScrobble", "left \"${track.title}\": a listen (played ${playedMs / 1000}s of ${duration / 1000}s), queued")
        scope.launch {
            sending.withLock {
                val q = queue()
                q.put(
                    JSONObject().put("artist", track.artist).put("track", track.title).put("album", track.album)
                        .put("duration", duration).put("timestamp", startedAtMs / 1000),
                )
                save(q)
            }
            flushPending()
        }
    }

    /** Sends what waits. False when listens are still kept because the network or ListenBrainz could not take them now. */
    suspend fun flushPending(): Boolean = flush().also { sent -> if (!sent) ScrobbleFlushWorker.schedule(context) }

    private suspend fun flush(): Boolean = sending.withLock {
        val token = token ?: return@withLock true
        // Off: what waits stays kept, and nothing asks the worker to come back.
        if (!_enabled.value) return@withLock true
        while (true) {
            val q = queue()
            if (q.length() == 0) return@withLock true
            if (!backoff.allows()) return@withLock false
            val n = minOf(q.length(), BATCH)
            val batch = (0 until n).map { q.getJSONObject(it) }
            val answer = com.ikko.aura.util.runCatchingCancellable { request("POST", "submit-listens", token, ListenBrainzRules.importBody(batch)) }
            // No network, a timeout: what is kept goes later, through the worker.
            val status = answer.getOrNull()?.first
            android.util.Log.i("LbScrobble", "sent $n: ${status ?: "no answer (${answer.exceptionOrNull()?.message})"} ${answer.getOrNull()?.second.orEmpty().take(160)}")
            if (status == null) return@withLock false
            when {
                status in 200..299 -> backoff.onSuccess()
                // The token is no longer valid: the account has to be connected again.
                status == 401 -> { logout(); return@withLock true }
                // Busy or down: later.
                status == 429 || status >= 500 -> { backoff.onFailure(if (status == 429) RATE_LIMIT_PAUSE_MS else 0L); return@withLock false }
                // Anything else is refused for good: dropped, so one bad listen does not stop the others.
            }
            val rest = JSONArray()
            for (i in n until q.length()) rest.put(q.get(i))
            save(rest)
        }
        @Suppress("UNREACHABLE_CODE")
        true
    }

    private fun queue(): JSONArray = runCatching { JSONArray(prefs.getString("pending", "[]")) }.getOrDefault(JSONArray())

    private fun save(q: JSONArray) {
        prefs.edit().putString("pending", q.toString()).apply()
        _pending.value = q.length()
    }

    /** One request, through the circuit breaker, cancellable: a caller's timeout closes the connection. The status and the body. */
    private suspend fun request(method: String, path: String, token: String, body: JSONObject?): Pair<Int, String> {
        var open: java.net.HttpURLConnection? = null
        try {
            return com.ikko.aura.util.abortableBlocking(abort = { open?.disconnect() }) {
                com.ikko.aura.net.NetGuard.exchange(
                    BASE + path,
                    setup = { connection ->
                        open = connection
                        connection.requestMethod = method
                        connection.connectTimeout = 8_000
                        connection.readTimeout = 12_000
                        connection.setRequestProperty("Authorization", "Token $token")
                        if (body != null) {
                            connection.doOutput = true
                            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                        }
                    },
                ) { connection, code ->
                    code to (if (code < 400) connection.inputStream else connection.errorStream)
                        ?.bufferedReader()?.use { it.readText() }.orEmpty()
                }
            }
        } catch (e: java.io.IOException) {
            backoff.onFailure()
            throw e
        }
    }

    private companion object {
        const val BASE = "https://api.listenbrainz.org/1/"
        const val BATCH = 50
        const val RATE_LIMIT_PAUSE_MS = 60_000L
    }
}
