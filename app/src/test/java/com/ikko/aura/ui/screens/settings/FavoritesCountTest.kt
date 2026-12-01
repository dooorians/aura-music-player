package com.ikko.aura.ui.screens.settings

import com.ikko.aura.data.model.Album
import com.ikko.aura.viewmodel.favoriteAlbumsOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FavoritesCountTest {
    @Test fun bothParts() = assertEquals("3 albums · 12 titres", favoritesCount(3, 12))
    @Test fun singulars() = assertEquals("1 album · 1 titre", favoritesCount(1, 1))
    @Test fun songsOnly() = assertEquals("4 titres", favoritesCount(0, 4))
    @Test fun albumsOnly() = assertEquals("2 albums", favoritesCount(2, 0))
    @Test fun nothing() = assertNull(favoritesCount(0, 0))

    private fun album(id: Long) = Album(id = id, title = "A$id", artist = "X", artistId = 1, artworkUri = null, trackCount = 2, year = 0)

    @Test fun favoriteAlbumsKeepLibraryOrderAndOnlyStarred() {
        val out = favoriteAlbumsOf(listOf(album(1), album(2), album(3)), emptyList(), emptyList(), setOf(3L, 1L))
        assertEquals(listOf(1L, 3L), out.map { it.id })
    }
}
