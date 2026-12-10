package com.ikko.aura.ui.screens.nowplaying

import android.net.TestUri
import com.ikko.aura.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueDuplicatesTest {
    private fun track(id: String, title: String, artist: String) = Track(
        id = id, title = title, artist = artist, album = "", artistId = 0, albumId = 0,
        artworkUri = null, contentUri = TestUri.INSTANCE, durationMs = 1000,
    )

    @Test fun countsRepeatsAfterTheCurrentSong() {
        val queue = listOf(
            track("0", "Avant", "A"),
            track("1", "Taxi", "Angèle"),
            track("2", "Vie", "Angèle"),
            track("3", "Taxi", "Angèle"), // même chanson, autre id
            track("2", "Vie", "Angèle"), // même id
            track("4", "Mots justes", "Angèle"),
        )
        assertEquals(2, countQueueDuplicates(queue, cur = 1))
        // Le dernier titre en cours, ou hors de la file : rien à compter.
        assertEquals(0, countQueueDuplicates(queue, cur = queue.lastIndex))
        assertEquals(0, countQueueDuplicates(queue, cur = -1))
    }
}
