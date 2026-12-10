package com.ikko.aura.ui.screens.nowplaying

/** Quand le lecteur doit reprendre la carte qu'il a perdue (voir la phase ouverte de NowPlayingScreen). */
internal object SheetRecovery {
    /**
     * Ouvert, la carte rendue (au bord, [edge] ≥ 1) et tenue par personne : une réouverture tombée dans l'image où la fermeture
     * la rendait. Une carte tenue par un autre lecteur, ou un lecteur fermé, ne se reprend pas.
     */
    fun reclaims(active: Boolean, edge: Float, ownerIsFree: Boolean): Boolean = active && ownerIsFree && edge >= 1f
}
