package com.ikko.aura.ui.screens.nowplaying

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetRecoveryTest {
    @Test fun openWithTheCardGivenBackTakesItAgain() {
        // Rouvert dans l'image où la fermeture rendait la carte : sans elle, le lecteur restait invisible et prenait les touchers.
        assertTrue(SheetRecovery.reclaims(active = true, edge = 1f, ownerIsFree = true))
    }

    @Test fun nothingElseIsTouched() {
        assertFalse(SheetRecovery.reclaims(active = false, edge = 1f, ownerIsFree = true))   // fermé
        assertFalse(SheetRecovery.reclaims(active = true, edge = 1f, ownerIsFree = false))   // carte tenue (un retour de page)
        assertFalse(SheetRecovery.reclaims(active = true, edge = 0.4f, ownerIsFree = true))  // en chemin
    }
}
