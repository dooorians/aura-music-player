package com.ikko.aura.player.smart

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Read-only access to what Automix has measured, for callers outside the playback service.
 *
 * [TrackAnalyzer] owns the writing side and lives in the service. This reads the same files —
 * one per track — which is all [SmartShuffle] needs, and means the library screen does not have
 * to reach into the player to ask.
 */
@Singleton
class AnalysisReader @Inject constructor(@ApplicationContext context: Context) {

    private val store = AnalysisStore(context)

    /**
     * Loads what is stored for each of [trackIds]. One file read apiece, off the main thread —
     * a library of a few thousand is a few milliseconds, and an id with nothing stored is
     * remembered as absent so a second pass costs no I/O at all.
     */
    /**
     * Lit d'avance les analyses gardées de [trackIds], une fois l'appli démarrée : le premier « Aléatoire » de Morceaux (le mélange qui
     * enchaîne les morceaux, voir SmartShuffle) les trouve en mémoire comme les suivants. Sans cela, il relisait et décodait les fichiers
     * de toute la bibliothèque à l'appui (~1,2 s de calcul, mesuré), pendant l'ouverture du lecteur qui le suit. En priorité basse, et
     * en s'arrêtant tant que l'écran est touché.
     */
    suspend fun warm(trackIds: List<String>) {
        // Derrière l'écran de lancement, rien n'est à l'écran : lues sur plusieurs fils à la fois, pour être prêtes avant qu'il se lève.
        val chunks = trackIds.chunked(WARM_STEP)
        var next = 0
        if (com.ikko.aura.startup.StartupGate.holding) {
            val cursor = java.util.concurrent.atomic.AtomicInteger(0)
            kotlinx.coroutines.coroutineScope {
                repeat(WARM_PARALLEL) {
                    launch(Dispatchers.IO) {
                        while (com.ikko.aura.startup.StartupGate.holding) {
                            val i = cursor.getAndIncrement()
                            if (i >= chunks.size) break
                            chunks[i].forEach { store.load(it) }
                        }
                    }
                }
            }
            next = cursor.get().coerceAtMost(chunks.size)
        }
        for (chunk in chunks.subList(next, chunks.size)) {
            // Derrière l'écran de lancement (rien à l'écran), à pleine vitesse ; l'appli affichée, en priorité basse et seulement au calme.
            if (com.ikko.aura.startup.FirstFrame.isDone) {
                withContext(com.ikko.aura.startup.StartupBackground.dispatcher) {
                    while (WarmPace.busy(android.os.SystemClock.uptimeMillis(), com.ikko.aura.ui.components.AuroraPace.lastTouchAt)) {
                        kotlinx.coroutines.delay(WarmPace.QUIET_MS / 4)
                    }
                    chunk.forEach { store.load(it) }
                }
            } else {
                withContext(Dispatchers.IO) { chunk.forEach { store.load(it) } }
            }
        }
    }

    suspend fun analysesFor(trackIds: List<String>): Map<String, TrackAnalysis> =
        withContext(Dispatchers.IO) {
            buildMap {
                trackIds.forEach { id -> store.load(id)?.let { put(id, it) } }
            }
        }
}

/** How many files are read between two looks at the screen. */
private const val WARM_STEP = 16

/** How many threads read them while the launch screen is up. */
private const val WARM_PARALLEL = 4

/** When reading ahead waits: while the screen was touched in the last [QUIET_MS]. */
internal object WarmPace {
    const val QUIET_MS = 1_500L

    fun busy(now: Long, lastTouchAt: Long): Boolean = now - lastTouchAt < QUIET_MS
}
