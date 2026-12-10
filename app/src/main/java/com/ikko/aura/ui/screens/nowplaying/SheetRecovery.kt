package com.ikko.aura.ui.screens.nowplaying

/** Quand le lecteur doit reprendre la carte qu'il a perdue (voir la phase ouverte de NowPlayingScreen). */
internal object SheetRecovery {
    /**
     * Ouvert et posé, mais la carte n'est tenue par personne : une réouverture tombée dans l'image où la fermeture la rendait.
     * Où que soit la carte (rendue au bord, ou remise en haut depuis). Une carte tenue par un autre lecteur ne se reprend pas.
     */
    fun reclaims(active: Boolean, ownerIsFree: Boolean): Boolean = active && ownerIsFree
}
