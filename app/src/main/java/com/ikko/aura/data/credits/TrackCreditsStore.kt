package com.ikko.aura.data.credits

import com.ikko.aura.data.cache.RemoteCacheDao
import com.ikko.aura.data.cache.RemoteCacheEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Who is on each YouTube Music song, by its id (`ytm:<videoId>`): the artists its page lists ("Titre · Angèle · Dua Lipa"), which the
 * source's lists and album pages leave out (they name the main artist only). Read once a song, one song at a time for the whole app,
 * and kept in the remote cache (`credits:<videoId>`, the names one a line; empty: nobody else), for good: a song's credits do not change.
 *
 * What is on screen is read first ([want], the last 40 asked, the newest first); then the library ([backlog]), with a pause between two.
 * A read that fails keeps nothing: the song is asked again the next time it is shown, and backlog reads back off exponentially so offline
 * or rate-limited sessions never burn through the library.
 */
@Singleton
class TrackCreditsStore internal constructor(
    private val dao: RemoteCacheDao,
    private val read: (String) -> List<String>,
    private val scope: CoroutineScope,
    private val backlogPauseMs: Long = 2_000L,
    private val enabled: () -> Boolean = { true },
    private val failureBackoffBaseMs: Long = 30_000L,
    private val failureBackoffMaxMs: Long = 600_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val awaitStart: suspend () -> Unit = {},
) {
    @Inject
    constructor(dao: RemoteCacheDao, ytm: com.ikko.aura.source.ytm.YtmClient) : this(
        dao = dao,
        read = { videoId -> ytm.details(videoId).artists },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        enabled = { ytm.isEnabled() },
        awaitStart = { com.ikko.aura.startup.FirstFrame.await() },
    )

    private val _credits = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    /** The credits known, by track id. */
    val credits: StateFlow<Map<String, List<String>>> = _credits.asStateFlow()

    private val lock = Any()
    private val onScreen = ArrayDeque<String>()
    private val waiting = ArrayDeque<String>()
    private val inBacklog = HashSet<String>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            awaitStart()
            val kept = runCatching { dao.getByPrefix(PREFIX, PREFIX_END) }.getOrDefault(emptyList())
            if (kept.isNotEmpty()) {
                val known = kept.associate { row -> YTM + row.key.removePrefix(PREFIX) to namesOf(row.value) }
                _credits.update { known + it }
            }
            work()
        }
    }

    private fun known(id: String) = id in _credits.value

    /** A row on screen shows [trackId]: its credits are read before anything else, when they are not known yet. */
    fun want(trackId: String) {
        if (!trackId.startsWith(YTM) || known(trackId)) return
        synchronized(lock) {
            onScreen.remove(trackId)
            onScreen.addFirst(trackId)
            while (onScreen.size > ON_SCREEN_MAX) onScreen.removeLast()
        }
        wake.trySend(Unit)
    }

    /** The songs of the library: read when nothing on screen waits, one every [backlogPauseMs]. */
    fun backlog(trackIds: List<String>) {
        synchronized(lock) {
            for (id in trackIds) if (id.startsWith(YTM) && !known(id) && inBacklog.add(id)) waiting.addLast(id)
        }
        wake.trySend(Unit)
    }

    private suspend fun work() {
        var consecutiveBacklogFailures = 0
        var backlogRetryAtMs = 0L
        while (true) {
            val isEnabled = enabled()
            val now = clockMs()
            val next = synchronized(lock) {
                if (!isEnabled) {
                    null
                } else {
                    onScreen.removeFirstOrNull()?.let { it to false }
                        ?: if (now >= backlogRetryAtMs) waiting.removeFirstOrNull()?.let { it to true } else null
                }
            }
            if (next == null) {
                val hasWaiting = synchronized(lock) { waiting.isNotEmpty() }
                if (isEnabled && hasWaiting && backlogRetryAtMs > now) {
                    withTimeoutOrNull(backlogRetryAtMs - now) { wake.receive() }
                } else {
                    wake.receive()
                }
                continue
            }
            val (id, fromBacklog) = next
            if (known(id)) continue
            val videoId = id.removePrefix(YTM)
            val names = try {
                read(videoId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (names != null) {
                consecutiveBacklogFailures = 0
                backlogRetryAtMs = 0L
                val distinct = names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                runCatching { dao.put(RemoteCacheEntity(PREFIX + videoId, distinct.joinToString("\n"), System.currentTimeMillis())) }
                _credits.update { it + (id to distinct) }
                if (fromBacklog) delay(backlogPauseMs)
            } else if (fromBacklog) {
                // Keep the item at the head of the backlog and back off exponentially instead of burning through the library.
                synchronized(lock) { waiting.addFirst(id) }
                val waitMs = (failureBackoffBaseMs * (1L shl consecutiveBacklogFailures.coerceAtMost(5)))
                    .coerceAtMost(failureBackoffMaxMs)
                consecutiveBacklogFailures++
                backlogRetryAtMs = clockMs() + waitMs
            }
        }
    }

    private fun namesOf(value: String) = value.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    private companion object {
        const val YTM = "ytm:"
        // Bumped to credits3: so previously cached entries containing studio/vocal/multi-name credits are re-read cleanly.
        const val PREFIX = "credits3:"
        /** Just past every `credits3:` key, for a range query. */
        const val PREFIX_END = "credits3;"
        const val ON_SCREEN_MAX = 40
    }
}
