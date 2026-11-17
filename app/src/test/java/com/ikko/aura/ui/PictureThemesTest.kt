package com.ikko.aura.ui

import com.ikko.aura.ui.components.AlbumTheme
import com.ikko.aura.ui.components.PictureThemes
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PictureThemesTest {
    @Test
    fun `a theme is found again by its picture, and the first one kept wins`() {
        val picture = Any()
        assertNull(PictureThemes.peek(picture))
        assertSame(AlbumTheme.Neutral, PictureThemes.remember(picture, AlbumTheme.Neutral))
        assertSame(AlbumTheme.Neutral, PictureThemes.remember(picture, AlbumTheme.Default))
        assertSame(AlbumTheme.Neutral, PictureThemes.peek(picture))
        assertNull(PictureThemes.peek(null))
    }
}
