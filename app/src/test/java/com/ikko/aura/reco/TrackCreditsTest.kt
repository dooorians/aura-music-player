package com.ikko.aura.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackCreditsTest {
    @Test fun namesFromEverySource() {
        val both = listOf("Angèle", "Dua Lipa")
        assertEquals(both, TrackCredits.names("Fever", "Angèle feat. Dua Lipa", null))
        assertEquals(both, TrackCredits.names("Fever (feat. Dua Lipa)", "Angèle", null))
        assertEquals(both, TrackCredits.names("Fever", "Angèle", listOf("Angèle", "Dua Lipa")))
    }

    @Test fun noFeatWhenAlone() {
        assertEquals("Angèle", TrackCredits.libraryLine("Balance ton quoi", "Angèle", listOf("Angèle")))
        assertEquals("Angèle", TrackCredits.libraryLine("Balance ton quoi", "Angèle", listOf("Angèle", "Angèle")))
    }

    @Test fun libraryLineNamesTheGuest() {
        assertEquals("Angèle feat. Dua Lipa", TrackCredits.libraryLine("Fever", "Angèle", listOf("Angèle", "Dua Lipa")))
    }

    @Test fun cleanTitleDropsTheFeat() {
        assertEquals("Fever", TrackCredits.cleanTitle("Fever (feat. Dua Lipa)"))
        assertEquals("Fever", TrackCredits.cleanTitle("Fever"))
    }

    @Test fun albumLine() {
        assertEquals("feat. Dua Lipa", TrackCredits.albumLine("Fever", "Angèle", listOf("Angèle", "Dua Lipa"), albumArtist = "Angèle"))
        assertNull(TrackCredits.albumLine("Balance ton quoi", "Angèle", listOf("Angèle"), albumArtist = "Angèle"))
        assertEquals("Rina Sawayama", TrackCredits.albumLine("Eye For An Eye", "Rina Sawayama", null, albumArtist = "Various Artists"))
    }

    @Test fun artistLeadOnOwnAndGuestPages() {
        val read = listOf("Angèle", "Dua Lipa")
        assertEquals("feat. Dua Lipa", TrackCredits.artistLead("Fever", "Angèle", read, pageArtist = "Angèle"))
        assertEquals("Angèle", TrackCredits.artistLead("Fever", "Angèle", read, pageArtist = "Dua Lipa"))
        assertNull(TrackCredits.artistLead("Balance ton quoi", "Angèle", listOf("Angèle"), pageArtist = "Angèle"))
    }

    @Test fun namesakeKept() {
        assertEquals("Ariana Grande", TrackCredits.artistLead("7 rings", "Ariana Grande", null, pageArtist = "Ariana"))
    }
}
