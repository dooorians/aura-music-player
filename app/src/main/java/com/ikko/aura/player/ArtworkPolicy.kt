package com.ikko.aura.player

/** Indices of queue items carrying artwork other than [keep], from highest to lowest. */
internal fun artworkIndicesToStrip(hasArtwork: List<Boolean>, keep: Int): List<Int> =
    hasArtwork.indices.reversed().filter { it != keep && hasArtwork[it] }
