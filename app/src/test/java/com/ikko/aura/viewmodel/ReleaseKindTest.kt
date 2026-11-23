package com.ikko.aura.viewmodel

import com.ikko.aura.reco.authority.ReleaseType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseKindTest {
    @Test
    fun `a title that says EP or single at its end tells the kind`() {
        assertEquals(ReleaseType.EP, ReleaseKindViewModel.fromTitle("Honey - EP"))
        assertEquals(ReleaseType.EP, ReleaseKindViewModel.fromTitle("Honey (EP)"))
        assertEquals(ReleaseType.SINGLE, ReleaseKindViewModel.fromTitle("Honey - Single"))
        assertEquals(ReleaseType.SINGLE, ReleaseKindViewModel.fromTitle("Honey [Single]"))
        assertEquals(ReleaseType.SINGLE, ReleaseKindViewModel.fromTitle("  honey - single  "))
    }

    @Test
    fun `a title that only contains the words says nothing`() {
        assertNull(ReleaseKindViewModel.fromTitle("Epic"))
        assertNull(ReleaseKindViewModel.fromTitle("Singles Going Steady"))
        assertNull(ReleaseKindViewModel.fromTitle("Step Into The EP Zone"))
        assertNull(ReleaseKindViewModel.fromTitle(null))
        assertNull(ReleaseKindViewModel.fromTitle(""))
    }

    @Test
    fun `the row says what it opens`() {
        assertEquals("Voir l'album", ReleaseKindViewModel.rowLabel(null))
        assertEquals("Voir l'album", ReleaseKindViewModel.rowLabel(ReleaseType.ALBUM))
        assertEquals("Voir l'EP", ReleaseKindViewModel.rowLabel(ReleaseType.EP))
        assertEquals("Voir le single", ReleaseKindViewModel.rowLabel(ReleaseType.SINGLE))
    }
}
