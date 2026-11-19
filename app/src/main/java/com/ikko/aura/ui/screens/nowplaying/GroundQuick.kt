package com.ikko.aura.ui.screens.nowplaying

/**
 * The player's ground, made at once for a song whose picture was not made ahead (skipping, a few songs a second): the same composition at a quarter of
 * the screen's size, from the small cover, drawn up to fill the screen until the full picture (a hundred milliseconds or more of composing) takes its place.
 * Without it the new song's title came with the previous song's picture, now that the pictures no longer dissolve into one another.
 */
internal object GroundQuick {
    const val DOWN = 4

    fun sizeOf(screenPx: Int): Int = (screenPx / DOWN).coerceAtLeast(1)
}
