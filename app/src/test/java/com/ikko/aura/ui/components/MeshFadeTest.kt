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
}
