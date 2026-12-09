package com.ikko.aura.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerNamesTest {
    @Test fun latinNamesSitClose() {
        assertTrue(PlayerMorph.namesSitClose("Call Me Maybe", "Carly Rae Jepsen"))
        assertTrue(PlayerMorph.namesSitClose("Déjà vu (feat. Zoë) — 2024!", "Angèle, Stromae"))
        assertTrue(PlayerMorph.namesSitClose("Кино", "Ἑλλάς"))
        assertTrue(PlayerMorph.namesSitClose("WOR\$T GIRL IN AMERICA ☆ #1", "Tove Lo"))
    }

    @Test fun tallerScriptsKeepTheirRoom() {
        assertFalse(PlayerMorph.namesSitClose("新宝島", "サカナクション"))
        assertFalse(PlayerMorph.namesSitClose("Supernatural", "뉴진스"))
        assertFalse(PlayerMorph.namesSitClose("ON VERRA | NEIRO 音色", "Angèle"))
        assertFalse(PlayerMorph.namesSitClose("ลูกทุ่ง", "Artist"))
        assertFalse(PlayerMorph.namesSitClose("Habibi", "عمرو دياب"))
        assertFalse(PlayerMorph.namesSitClose("Jai Ho", "ए. आर. रहमान"))
    }
}
