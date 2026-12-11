package com.ikko.aura.player.smart

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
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
    suspend fun warm(trackIds: List<String>) = withContext(com.ikko.aura.startup.StartupBackground.dispatcher) {
        for ((i, id) in trackIds.withIndex()) {
            if (i % WARM_STEP == 0) {
                while (WarmPace.busy(android.os.SystemClock.uptimeMillis(), com.ikko.aura.ui.components.AuroraPace.lastTouchAt)) {
                    kotlinx.coroutines.delay(WarmPace.QUIET_MS / 4)
                }
            }
            store.load(id)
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

/** When reading ahead waits: while the screen was touched in the last [QUIET_MS]. */
internal object WarmPace {
    const val QUIET_MS = 1_500L

    fun busy(now: Long, lastTouchAt: Long): Boolean = now - lastTouchAt < QUIET_MS
}
