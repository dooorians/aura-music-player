package com.ikko.aura.ui.screens.nowplaying

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetRecoveryTest {
    @Test fun openWithoutTheCardTakesItAgain() {
        // Rouvert dans l'image où la fermeture rendait la carte : sans elle, le lecteur restait invisible et prenait les touchers.
        assertTrue(SheetRecovery.reclaims(active = true, ownerIsFree = true))
    }

    @Test fun nothingElseIsTouched() {
        assertFalse(SheetRecovery.reclaims(active = false, ownerIsFree = true))   // fermé
        assertFalse(SheetRecovery.reclaims(active = true, ownerIsFree = false))   // carte tenue
    }
}
