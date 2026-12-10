package com.ikko.aura.player

/**
 * Ce que la session résout tout de suite et ce qui peut attendre, quand des titres arrivent dans la file (voir
 * [AuraSessionCallback.onAddMediaItems]).
 */
internal object SessionResolvePlan {
    /** Jusqu'à tant de titres (un ajout, une pochette mise à jour, un album), tout est résolu tout de suite, comme toujours. */
    const val EAGER_MAX = 32

    /** Quand la file différée est vérifiée : l'ouverture du lecteur (~550 ms) et le changement de chanson passés. */
    const val VERIFY_AFTER_MS = 2_500L

    /**
     * Les positions des titres qui peuvent partir avec l'adresse qu'ils portent et être vérifiés après ; null quand tout est à
     * résoudre tout de suite (une petite file). [hasAddress] dit, pour chaque titre, s'il porte déjà une adresse.
     */
    fun deferrable(hasAddress: List<Boolean>): List<Int>? {
        if (hasAddress.size <= EAGER_MAX) return null
        return hasAddress.indices.filter { hasAddress[it] }
    }

    /**
     * Les plages de la file à remplacer d'un coup pour poser les adresses vérifiées : au plus deux, avant et après le titre qui joue
     * ([playing], jamais touché), chacune du premier au dernier titre changé de son côté. Remplacés un par un, chaque remplacement
     * refaisait toute la file de Media3 sur le fil de l'interface : pour une bibliothèque mélangée, des secondes, et l'appli ne
     * répondait plus. Les titres inchangés d'une plage sont rendus tels quels (Media3 les garde).
     */
    fun replacementRanges(playing: Int, changed: BooleanArray): List<IntRange> {
        fun span(from: Int, until: Int): IntRange? {
            var first = -1
            var last = -1
            for (i in from until until) if (changed[i]) { if (first < 0) first = i; last = i }
            return if (first < 0) null else first..last
        }
        val p = playing.coerceIn(-1, changed.size)
        return listOfNotNull(span(0, p.coerceAtLeast(0)), span((p + 1).coerceAtLeast(0), changed.size))
    }
}
