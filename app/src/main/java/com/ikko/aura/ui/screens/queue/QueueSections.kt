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

/**
 * List index of the "EN LECTURE" section header inside [QueueList]'s [LazyColumn]:
 * - `0` when there are no played tracks (`currentIndex <= 0`).
 * - `1 + currentIndex` when "DÉJÀ ÉCOUTÉS" (`0`) + played entries (`1..currentIndex`) sit above it.
 */
internal fun nowPlayingHeaderIndex(currentIndex: Int): Int =
    if (currentIndex > 0) 1 + currentIndex else 0

/** List index of the "EN LECTURE" card itself (immediately below its section header). */
internal fun nowPlayingCardIndex(currentIndex: Int): Int =
    nowPlayingHeaderIndex(currentIndex) + 1

/**
 * Initial scroll target when opening the queue: lands directly on the "EN LECTURE" header
 * so the maximum number of "À SUIVRE" tracks are visible immediately, while "DÉJÀ ÉCOUTÉS"
 * remains cleanly reachable by scrolling up.
 */
internal fun scrollTargetForNowPlaying(currentIndex: Int, queueSize: Int): Int =
    if (queueSize <= 0) 0 else nowPlayingHeaderIndex(currentIndex.coerceIn(0, queueSize - 1))

/**
 * Maps a logical [queueIndex] (`0 until queueSize`) to its exact item index inside [QueueList]'s
 * sectioned [LazyColumn]:
 *  - `[0]` "DÉJÀ ÉCOUTÉS" header + `[1..currentIndex]` played rows (only when `currentIndex > 0`)
 *  - `[nowPlayingHeaderIndex]` "EN LECTURE" header + `[nowPlayingCardIndex]` active card
 *  - `[nowPlayingCardIndex + 1]` "À SUIVRE • N TITRES" header (only when `currentIndex < queueSize - 1`)
 *  - upcoming rows, with an optional "Lecture automatique" heading inserted before `autoplayFrom`
 *    when `autoplayFrom != null && autoplayFrom > currentIndex`.
 */
internal fun listIndexOfEntry(queueIndex: Int, currentIndex: Int, autoplayFrom: Int?): Int {
    val cur = currentIndex.coerceAtLeast(0)
    if (queueIndex < cur) return 1 + queueIndex
    val cardIdx = nowPlayingCardIndex(cur)
    if (queueIndex == cur) return cardIdx
    // +1 for the "À SUIVRE • N TITRES" header right after the active card.
    val base = cardIdx + 2 + (queueIndex - cur - 1)
    val hasAutoplayDivider = autoplayFrom != null && autoplayFrom > cur
    return if (hasAutoplayDivider && queueIndex >= autoplayFrom) base + 1 else base
}

/**
 * Maps an upcoming [queueIndex] (`currentIndex + 1 until queueSize`) to its exact item index
 * inside the Apple Music–style [QueueList] when showing "À suivre":
 * `[0]` 3-pill control bar, `[1]` queue progress header, `[2..]` upcoming tracks (plus optional "Lecture automatique" heading).
 */
internal fun upcomingListIndexOfEntry(queueIndex: Int, currentIndex: Int, autoplayFrom: Int?): Int {
    val cur = currentIndex.coerceAtLeast(0)
    val base = 2 + (queueIndex - cur - 1).coerceAtLeast(0)
    val hasAutoplayDivider = autoplayFrom != null && autoplayFrom > cur
    return if (hasAutoplayDivider && queueIndex >= autoplayFrom) base + 1 else base
}
