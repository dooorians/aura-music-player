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

    @Test fun pageCreditVetoesDuetSplitForTwoWordBands() {
        // "Black Country, New Road" read as one band must stay whole, not split into 3 names.
        assertEquals(
            listOf("Black Country, New Road"),
            TrackCredits.names("Concorde", "Black Country, New Road", listOf("Black Country, New Road")),
        )
        assertEquals(
            "Black Country, New Road",
            TrackCredits.libraryLine("Concorde", "Black Country, New Road", listOf("Black Country, New Road")),
        )
        assertEquals(
            listOf("Daryl Hall & John Oates"),
            TrackCredits.names("Maneater", "Daryl Hall & John Oates", listOf("Daryl Hall & John Oates")),
        )
        // With a guest on the page too, the band still stays whole.
        assertEquals(
            listOf("Black Country, New Road", "Guest Artist"),
            TrackCredits.names("Song", "Black Country, New Road", listOf("Black Country, New Road", "Guest Artist")),
        )
    }

    @Test fun albumAndArtistPagesSplitSemicolonSlashAndXSeparators() {
        assertEquals("feat. Dua Lipa", TrackCredits.albumLine("Fever", "Angèle; Dua Lipa", null, albumArtist = "Angèle"))
        assertEquals("feat. Dua Lipa", TrackCredits.albumLine("Fever", "Angèle x Dua Lipa", null, albumArtist = "Angèle"))
        assertEquals("feat. Dua Lipa", TrackCredits.albumLine("Fever", "Angèle / Dua Lipa", null, albumArtist = "Angèle"))
        assertEquals("feat. Dua Lipa", TrackCredits.artistLead("Fever", "Angèle; Dua Lipa", null, pageArtist = "Angèle"))
        // "AC/DC" without spaces stays one artist.
        assertNull(TrackCredits.albumLine("Back in Black", "AC/DC", null, albumArtist = "AC/DC"))
    }

    @Test fun libraryArtistsUpdateInvalidatesMemoizedLines() {
        TrackCredits.libraryArtists = emptySet()
        assertEquals("Angèle & Damso", TrackCredits.libraryLine("Song", "Angèle & Damso", null))
        TrackCredits.libraryArtists = setOf("angele", "damso")
        assertEquals("Angèle feat. Damso", TrackCredits.libraryLine("Song", "Angèle & Damso", null))
        TrackCredits.libraryArtists = emptySet()
    }
}
