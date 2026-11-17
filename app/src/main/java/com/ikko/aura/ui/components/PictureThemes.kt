package com.ikko.aura.ui.components

import android.graphics.Bitmap
import java.util.IdentityHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The theme of a picture, kept by the picture itself: made once, off the main thread, and found at once by whoever
 * draws that picture again. A page opening must not run a palette pass in the frame it opens in.
 */
object PictureThemes {
    private const val KEPT = 24

    /** By identity: the same decoded picture, not an equal one (comparing pixels would cost what this saves). */
    private val themes = IdentityHashMap<Any, AlbumTheme>()
    private val order = ArrayDeque<Any>()

    fun peek(picture: Any?): AlbumTheme? = if (picture == null) null else synchronized(themes) { themes[picture] }

    suspend fun of(picture: Bitmap, seed: Int): AlbumTheme {
        peek(picture)?.let { return it }
        val made = withContext(Dispatchers.Default) { albumThemeFromBitmap(picture, seed) }
        return remember(picture, made)
    }

    internal fun remember(picture: Any, theme: AlbumTheme): AlbumTheme = synchronized(themes) {
        themes[picture]?.let { return it }
        themes[picture] = theme
        order.addLast(picture)
        while (order.size > KEPT) themes.remove(order.removeFirst())
        theme
    }
}
