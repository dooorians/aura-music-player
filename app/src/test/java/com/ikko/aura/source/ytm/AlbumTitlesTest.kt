package com.ikko.aura.source.ytm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AlbumTitlesTest {

    @Test
    fun `case, punctuation and spaces do not tell two titles apart`() {
        assertEquals(AlbumTitles.key("Best Friend's Brother"), AlbumTitles.key("best friends brother"))
    }

    @Test
    fun `what is in brackets is left out`() {
        assertEquals(AlbumTitles.key("Make It Shine"), AlbumTitles.key("Make It Shine (Victorious Theme)"))
        assertEquals(AlbumTitles.key("Song 2 You"), AlbumTitles.key("Song 2 You [Remastered]"))
    }

    @Test
    fun `a title that is only brackets keeps its words`() {
        assertEquals("intro", AlbumTitles.key("(Intro)"))
    }

    @Test
    fun `an album taken down and put up again under a longer name has the same head`() {
        assertEquals(
            AlbumTitles.head("Victorious 2.0 (More Music from the TV Show \"Victorious\")"),
            AlbumTitles.head("Victorious 2.0: More Music From The Hit TV Show (feat. Victoria Justice)"),
        )
        assertNotEquals(
            AlbumTitles.head("Victorious 2.0 (More Music from the TV Show \"Victorious\")"),
            AlbumTitles.head("Victorious 3.0 (Even More Music from the Hit TV Show)"),
        )
    }

    @Test
    fun `different songs stay different`() {
        assertNotEquals(AlbumTitles.key("Give It Up"), AlbumTitles.key("Give It Away"))
    }
}
