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
}
