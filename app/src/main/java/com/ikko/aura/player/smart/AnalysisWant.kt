package com.ikko.aura.player.smart

/**
 * Quand une analyse Automix déjà lancée n'a plus lieu d'être : le morceau n'est plus attendu (un « Aléatoire », des « suivant » l'ont
 * sorti de la suite). Une analyse dure des dizaines de secondes de calcul (mesuré : 56 s pour un morceau, ~35-40 s de CPU) ; abandonnée
 * entre deux étapes, elle rend le cœur au lieu de mesurer un morceau qui ne sera pas joué. Rien n'est enregistré pour lui : redemandé
 * plus tard, il est analysé normalement.
 */
internal object AnalysisWant {
    /**
     * Abandonnée quand la surveillance, qui demande toujours ce qu'elle attend (au moins toutes les 2 s), n'a plus demandé ce morceau
     * depuis [staleMs] tout en continuant à en demander d'autres. Sans aucune demande (lecture en pause), rien n'est abandonné.
     */
    fun abandoned(wantedAt: Long, lastAskAt: Long, staleMs: Long): Boolean = lastAskAt - wantedAt > staleMs

    /** Lancée à un point d'arrêt d'une analyse devenue inutile. Une Error et non une Exception : le décodeur, qui prend toute
     * Exception pour un décodage raté, la laisse passer, et rien n'est compté comme un échec. */
    class Abandoned : Error("analyse abandonnée : morceau plus attendu") {
        override fun fillInStackTrace(): Throwable = this
    }

    private val watched = ThreadLocal<(() -> Boolean)?>()

    /** Fait [block] en arrêtant aux points d'arrêt ([checkpoint]) dès que [stillWanted] dit non. */
    fun <T> watching(stillWanted: () -> Boolean, block: () -> T): T {
        val before = watched.get()
        watched.set(stillWanted)
        try {
            return block()
        } finally {
            watched.set(before)
        }
    }

    /** Un point d'arrêt : rien hors d'une analyse surveillée ; dans une analyse devenue inutile, l'arrête. */
    fun checkpoint() {
        val stillWanted = watched.get() ?: return
        if (!stillWanted()) throw Abandoned()
    }
}
