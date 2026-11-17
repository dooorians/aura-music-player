package com.ikko.aura.viewmodel

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerUiRulesTest {
    // --- shownAsPlaying: the pause button and the moving bars do not blink while a song is swapped for another.

    @Test fun `playing is shown as playing`() =
        assertTrue(shownAsPlaying(isPlaying = true, playWhenReady = true, playbackState = Player.STATE_READY))

    @Test fun `loading the next song with the wish to play is still shown as playing`() =
        assertTrue(shownAsPlaying(isPlaying = false, playWhenReady = true, playbackState = Player.STATE_BUFFERING))

    @Test fun `loading while paused by the user is shown as paused`() =
        assertFalse(shownAsPlaying(isPlaying = false, playWhenReady = false, playbackState = Player.STATE_BUFFERING))

    @Test fun `ready but paused is shown as paused`() =
        assertFalse(shownAsPlaying(isPlaying = false, playWhenReady = false, playbackState = Player.STATE_READY))

    @Test fun `the end of the queue is shown as paused even with the wish to play`() =
        assertFalse(shownAsPlaying(isPlaying = false, playWhenReady = true, playbackState = Player.STATE_ENDED))

    @Test fun `idle is shown as paused even with the wish to play`() =
        assertFalse(shownAsPlaying(isPlaying = false, playWhenReady = true, playbackState = Player.STATE_IDLE))

    // --- PendingQueueGuard: the player still names the song it had while the fade of the old one runs.

    @Test fun `nothing is stale when no queue was asked for`() =
        assertFalse(PendingQueueGuard().isStale("a", nowMs = 0))

    @Test fun `the old song is stale while the asked one has not arrived`() {
        val g = PendingQueueGuard()
        g.expect("new", nowMs = 1_000)
        assertTrue(g.isStale("old", nowMs = 1_500))
        assertTrue(g.isStale("old", nowMs = 3_999))
    }

    @Test fun `the asked song arriving ends the wait for good`() {
        val g = PendingQueueGuard()
        g.expect("new", nowMs = 1_000)
        assertFalse(g.isStale("new", nowMs = 1_800))
        // A skip a moment later is a real change, not a stale report.
        assertFalse(g.isStale("other", nowMs = 1_900))
    }

    @Test fun `after the window the wait is given up`() {
        val g = PendingQueueGuard()
        g.expect("new", nowMs = 1_000)
        assertFalse(g.isStale("old", nowMs = 4_000))
        assertFalse(g.isStale("old", nowMs = 4_001))
    }

    @Test fun `a newer request replaces the older one`() {
        val g = PendingQueueGuard()
        g.expect("first", nowMs = 1_000)
        g.expect("second", nowMs = 1_200)
        assertTrue(g.isStale("first", nowMs = 1_500))
        assertFalse(g.isStale("second", nowMs = 1_600))
        assertEquals(false, g.isStale("first", nowMs = 1_700))
    }
}
