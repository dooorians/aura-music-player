package com.ikko.aura.ui.screens.queue

/**
 * Where the queue's recommended songs (those the automatic playback of similar music added) begin, as an index into the queue: the start of the run of
 * them that holds the song playing or comes after it, whole (the run is followed back to its first song, even before the one playing, so that the place
 * of the heading does not move while the listener goes through the run). Null when there are none to come.
 */
internal fun autoplayRunStart(keys: List<Long>, autoplayKeys: Set<Long>, currentIndex: Int): Int? {
    if (autoplayKeys.isEmpty()) return null
    var start = (maxOf(currentIndex, 0) until keys.size).firstOrNull { keys[it] in autoplayKeys } ?: return null
    while (start > 0 && keys[start - 1] in autoplayKeys) start--
    return start
}

/** The place in the list of the queue's entry [queueIndex], when a heading stands in front of entry [autoplayFrom] (and takes a place of its own). */
internal fun listIndexOfEntry(queueIndex: Int, autoplayFrom: Int?): Int =
    if (autoplayFrom != null && queueIndex >= autoplayFrom) queueIndex + 1 else queueIndex

/** Where to scroll to put entry [queueIndex] first: the heading itself when that entry is the first recommended one. */
internal fun scrollTargetOfEntry(queueIndex: Int, autoplayFrom: Int?): Int =
    if (autoplayFrom != null && queueIndex == autoplayFrom) autoplayFrom else listIndexOfEntry(queueIndex, autoplayFrom)
