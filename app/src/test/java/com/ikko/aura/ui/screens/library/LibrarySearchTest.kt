package com.ikko.aura.ui.screens.library

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySearchTest {
    @Test fun blankQueryMatchesAll() { assertTrue(matchesLibraryQuery("   ", "Anything")) }
    @Test fun ignoresCase() { assertTrue(matchesLibraryQuery("daft", "Daft Punk")) }
    @Test fun ignoresAccents() {
        assertTrue(matchesLibraryQuery("helene", "Hélène Ségara"))
        assertTrue(matchesLibraryQuery("Élo", "elodie"))
    }
    @Test fun anyFieldMatches() { assertTrue(matchesLibraryQuery("punk", "Around the World", "Daft Punk")) }
    @Test fun noMatch() { assertFalse(matchesLibraryQuery("zz", "Daft Punk", "Discovery")) }
    @Test fun trimsQuery() { assertTrue(matchesLibraryQuery(" daft ", "Daft Punk")) }
    @Test fun toleratesSpellingTypos() {
        assertTrue(matchesLibraryQuery("daft pnk", "Daft Punk"))
        assertTrue(matchesLibraryQuery("radihead", "Radiohead"))
        assertTrue(matchesLibraryQuery("daftpunk", "Daft Punk"))
        assertFalse(matchesLibraryQuery("metallica", "Daft Punk"))
    }
}
