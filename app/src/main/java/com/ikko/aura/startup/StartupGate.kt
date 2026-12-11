package com.ikko.aura.startup

/**
 * Combien de temps l'écran de lancement reste : jusqu'à ce que l'Accueil soit chargé et que les analyses du premier « Aléatoire »
 * soient lues (voir AnalysisReader.warm), jamais plus de [MAX_HOLD_MS]. Mesuré sur l'iKKO : les deux premières secondes après le
 * lancement prenaient 2,5 à 2,9 cœurs (bibliothèque, Accueil, base) ; ce qu'on touchait alors saccadait, et le premier Aléatoire
 * relisait 1,2 s d'analyses. Tenu derrière l'écran de lancement, ce travail ne gêne plus rien, et l'appli s'ouvre prête.
 */
object StartupGate {
    /** Au plus : l'appli s'ouvre quoi qu'il reste à charger (le reste continue derrière, en priorité basse). */
    const val MAX_HOLD_MS = 2_000L

    @Volatile var homeLoaded = false

    /** Whether the launch screen is still up (the window holds its first frame). */
    @Volatile var holding = true
    @Volatile var analysesReady = false

    /** Whether the window may draw, [heldMs] after the activity was created. */
    fun ready(heldMs: Long): Boolean = shouldRelease(homeLoaded, analysesReady, heldMs)

    internal fun shouldRelease(homeLoaded: Boolean, analysesReady: Boolean, heldMs: Long): Boolean =
        (homeLoaded && analysesReady) || heldMs >= MAX_HOLD_MS
}
