package com.ikko.aura.viewmodel

import com.ikko.aura.ui.components.AlbumTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumPageTest {
    @Test fun `a page that was worked out is settled`() {
        assertTrue(AlbumPage(AlbumTheme.Neutral, FileTags()).settled)
    }

    @Test fun `the page held in its place until the colours are worked out is not settled`() {
        val placeholder = AlbumPage.placeholder(year = 2015)
        assertFalse(placeholder.settled)
        assertEquals(AlbumTheme.Neutral, placeholder.theme)
        assertEquals(2015, placeholder.tags.year)
    }
}
