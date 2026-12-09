package com.ikko.aura.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerNamesTest {
    @Test fun latinGreekAndCyrillicArtistsSitAsTheyAre() {
        assertFalse(PlayerMorph.artistNeedsLift("Djo"))
        assertFalse(PlayerMorph.artistNeedsLift("Angèle, Stromae — 2024!"))
        assertFalse(PlayerMorph.artistNeedsLift("Кино"))
        assertFalse(PlayerMorph.artistNeedsLift("Ἑλλάς"))
    }

    @Test fun otherScriptsAreLiftedALittleToLookAsClose() {
        // Measured: 多田葵 reaches the Latin capitals' height but weighs low; it read further from the title than the others.
        assertTrue(PlayerMorph.artistNeedsLift("多田葵"))
        assertTrue(PlayerMorph.artistNeedsLift("サカナクション"))
        assertTrue(PlayerMorph.artistNeedsLift("뉴진스"))
        assertTrue(PlayerMorph.artistNeedsLift("Rina Sawayama, 宇多田ヒカル"))
        assertTrue(PlayerMorph.artistNeedsLift("عمرو دياب"))
    }
}
