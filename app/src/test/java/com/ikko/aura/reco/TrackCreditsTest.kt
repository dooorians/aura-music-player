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

    @Test fun aDuetFieldIsSplitWhenThePageArtistIsInIt() {
        assertEquals("feat. Pabllo Vittar", TrackCredits.albumLine("Comme des Garçons", "Rina Sawayama and Pabllo Vittar", null, albumArtist = "Rina Sawayama"))
        assertEquals("feat. Pabllo Vittar", TrackCredits.artistLead("Comme des Garçons", "Rina Sawayama & Pabllo Vittar", null, pageArtist = "Rina Sawayama"))
        // A band's own name stays whole.
        assertNull(TrackCredits.albumLine("September", "Earth, Wind & Fire", null, albumArtist = "Earth, Wind & Fire"))
        assertEquals("Simon & Garfunkel", TrackCredits.libraryLine("The Boxer", "Simon & Garfunkel", null))
    }

    @Test fun aDuetIsTwoArtistsWhereverItIsShown() {
        assertEquals(listOf("Rina Sawayama", "Pabllo Vittar"), TrackCredits.names("Comme des Garçons", "Rina Sawayama and Pabllo Vittar", null))
        assertEquals("Rina Sawayama feat. Pabllo Vittar", TrackCredits.libraryLine("Comme des Garçons", "Rina Sawayama & Pabllo Vittar", null))
        // Short names are split only when each is an artist the library knows.
        assertEquals(listOf("Angèle & Damso"), TrackCredits.names("Song", "Angèle & Damso", null))
        assertEquals(listOf("Angèle", "Damso"), TrackCredits.names("Song", "Angèle & Damso", null, known = { it in setOf("angele", "damso") }))
        // Bands stay whole.
        assertEquals(listOf("Simon & Garfunkel"), TrackCredits.names("The Boxer", "Simon & Garfunkel", null))
        assertEquals(listOf("Earth, Wind & Fire"), TrackCredits.names("September", "Earth, Wind & Fire", null))
        assertEquals(listOf("Florence + the Machine"), TrackCredits.names("Dog Days", "Florence + the Machine", null))
    }

    @Test fun namesakeKept() {
        assertEquals("Ariana Grande", TrackCredits.artistLead("7 rings", "Ariana Grande", null, pageArtist = "Ariana"))
    }
}
