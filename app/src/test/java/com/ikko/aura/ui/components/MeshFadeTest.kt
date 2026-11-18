package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshFadeTest {
    // --- how long the background takes to change colours

    @Test fun `a change of cover goes over in 450 ms`() = assertEquals(450, MeshFade.of(returning = false))

    @Test fun `the way back to Home or the Library goes over in 150 ms`() = assertEquals(150, MeshFade.of(returning = true))

    // --- a page's colours that the background must no longer take, once the way back to the tabs has begun

    private class Theme

    @Test fun `on a page the colours are its own`() {
        val t = Theme()
        assertFalse(MeshFade.isStale(onTabs = false, current = t, lastOffTabs = t))
    }

    @Test fun `back on the tabs, the colours of the page that was left are stale until it lets them go`() {
        val t = Theme()
        assertTrue(MeshFade.isStale(onTabs = true, current = t, lastOffTabs = t))
    }

    @Test fun `once the page has let them go there is nothing stale`() {
        assertFalse(MeshFade.isStale(onTabs = true, current = null, lastOffTabs = Theme()))
    }

    @Test fun `colours that a tab asked for itself are not stale`() {
        // Home lighting itself with a mood while the page that was left still shows its own: different colours, so Home's are the ones taken.
        assertFalse(MeshFade.isStale(onTabs = true, current = Theme(), lastOffTabs = Theme()))
    }

    @Test fun `with no page seen before nothing is stale`() {
        assertFalse(MeshFade.isStale(onTabs = true, current = Theme(), lastOffTabs = null))
    }

    // --- an album's page that has not yet said what colours it has: the background keeps the ones it has

    @Test fun `an album's page with no colours yet is waited for`() {
        assertTrue(MeshFade.waitingForAlbum("album/12", onTabs = false, pageTheme = null))
        assertTrue(MeshFade.waitingForAlbum("ytm_album/abc", onTabs = false, pageTheme = null))
        assertTrue(MeshFade.waitingForAlbum("remote_album/x", onTabs = false, pageTheme = null))
    }

    @Test fun `an album's page with its colours is not waited for`() {
        assertFalse(MeshFade.waitingForAlbum("album/12", onTabs = false, pageTheme = Theme()))
    }

    @Test fun `no wait on the tabs, where the page that was left lets its colours go`() {
        assertFalse(MeshFade.waitingForAlbum("album/12", onTabs = true, pageTheme = null))
    }

    @Test fun `no wait on a page that may never have colours`() {
        // An artist with no photo, a playlist, a setting: they never say, and the background must not hold for them.
        assertFalse(MeshFade.waitingForAlbum("artist/9", onTabs = false, pageTheme = null))
        assertFalse(MeshFade.waitingForAlbum("playlist/3", onTabs = false, pageTheme = null))
        assertFalse(MeshFade.waitingForAlbum("settings", onTabs = false, pageTheme = null))
        assertFalse(MeshFade.waitingForAlbum(null, onTabs = false, pageTheme = null))
    }
}
