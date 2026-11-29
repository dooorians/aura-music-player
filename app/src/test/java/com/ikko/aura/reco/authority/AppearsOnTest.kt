package com.ikko.aura.reco.authority

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearsOnTest {
    @Test fun creditedOnAFeature() = assertTrue(AppearsOn.credits("Rina Sawayama", "Charli xcx feat. Rina Sawayama"))

    @Test fun creditedInTheSongTitle() {
        assertTrue(AppearsOn.creditsSong("Rina Sawayama", "Charli xcx", "Beg For You (feat. Rina Sawayama)"))
        assertTrue(AppearsOn.creditsSong("Rina Sawayama", "Rina Sawayama", "Eye For An Eye"))
        assertFalse(AppearsOn.creditsSong("Rina Sawayama", "Charli xcx", "Club classics"))
    }

    @Test fun notANamesake() = assertFalse(AppearsOn.credits("Ariana", "Someone feat. Ariana Grande"))

    @Test fun aNameHoldingASeparatorIsNotOneOfItsWords() {
        assertFalse(AppearsOn.credits("Tyler, The Creator", "Tyler Joseph & Tyler"))
        assertFalse(AppearsOn.credits("Earth, Wind & Fire", "Arcade Fire feat. Fire"))
        assertTrue(AppearsOn.credits("Tyler, The Creator", "Kali Uchis feat. Tyler, The Creator"))
        assertTrue(AppearsOn.credits("Earth, Wind & Fire", "The Emotions & Earth, Wind & Fire"))
    }

    @Test fun anotherArtistsAlbum() = assertTrue(AppearsOn.isOtherArtist("Rina Sawayama", "Charli xcx"))

    @Test fun ownDuoIsNotOther() = assertFalse(AppearsOn.isOtherArtist("Rina Sawayama", "Rina Sawayama & Elton John"))

    @Test fun soundtrackTitles() {
        listOf(
            "John Wick: Chapter 4 (Original Motion Picture Soundtrack)",
            "Arcane League of Legends (Soundtrack from the Animated Series)",
            "Bande originale du film",
            "Dune OST",
            "Interstellar (Original Score)",
        ).forEach { assertTrue(it, AppearsOn.isSoundtrackTitle(it)) }
        assertFalse(AppearsOn.isSoundtrackTitle("Grand Theft Auto VI: The Album"))
        assertFalse(AppearsOn.isSoundtrackTitle("Lost in the Host"))
    }

    @Test fun fallbackDropsCommercialCompilations() {
        assertFalse(AppearsOn.keepsByTitle("NRJ Hits 2024", "Various Artists"))
        assertFalse(AppearsOn.keepsByTitle("Summer Hits", "Charli xcx"))
        assertTrue(AppearsOn.keepsByTitle("John Wick: Chapter 4 (Original Motion Picture Soundtrack)", "Various Artists"))
        assertTrue(AppearsOn.keepsByTitle("BRAT", "Charli xcx"))
        assertFalse(AppearsOn.keepsByTitle("Karaoke Hits", "Charli xcx"))
        assertFalse(AppearsOn.keepsByTitle("Les tubes de l'été", "Multi-interprètes"))
    }

    @Test fun musicBrainzTypes() {
        assertTrue(AppearsOn.keepsByTypes("Album", emptyList()))
        assertTrue(AppearsOn.keepsByTypes("Single", emptyList()))
        assertTrue(AppearsOn.keepsByTypes("Album", listOf("Soundtrack")))
        assertTrue(AppearsOn.keepsByTypes("Album", listOf("Compilation", "Soundtrack")))
        assertFalse(AppearsOn.keepsByTypes("Album", listOf("Compilation")))
        assertFalse(AppearsOn.keepsByTypes("Album", listOf("DJ-mix")))
        assertFalse(AppearsOn.keepsByTypes("Broadcast", emptyList()))
        assertFalse(AppearsOn.keepsByTypes(null, emptyList()))
    }
}
