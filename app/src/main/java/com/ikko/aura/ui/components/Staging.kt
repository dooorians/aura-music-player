package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Building a page takes 30 to 90 ms of one frame, the very frame its trip starts on, when everything of it is built at once. These two put off what
 * is not seen yet; what is seen, and when, does not change.
 */
internal object Staging {
    /** Rows built by each frame of an opening (1/frame fits inside the 11.1ms 90Hz budget while still finishing every row 50-70ms before it rises). */
    const val ROWS_PER_FRAME = 1
    /** About a screen of them: from there the list builds its own as it always does. */
    const val ROWS_MAX = 8

    /** The rows built after [built] of them, a frame later. */
    fun next(built: Int): Int = if (built + ROWS_PER_FRAME >= ROWS_MAX) Int.MAX_VALUE else built + ROWS_PER_FRAME
}

/**
 * How many rows of a page are built: none on the first frame of the trip that opens it, then one more each frame. They are transparent until 170 ms
 * into the trip (see [heroRise]), long after the last is there. All of them at once on a page that is not being opened by a trip: one come back to
 * must find its list, scrolled where it was.
 */
@Composable
fun rememberRowsBuilt(hero: HeroState = LocalHero.current): State<Int> {
    // Stage rows 1/frame for ALL hero openings (including from the full-screen player) so Frame 1
    // never composes/measures 15+ rows at once (which caused a 43ms Draw spike on Player -> Album).
    val built = remember { mutableIntStateOf(if (hero.phase == HeroPhase.Opening) 0 else Int.MAX_VALUE) }
    LaunchedEffect(Unit) {
        while (built.intValue != Int.MAX_VALUE) {
            withFrameNanos { }
            built.intValue = Staging.next(built.intValue)
        }
    }
    return built
}

/**
 * Whether what is under or beside the page shown may be built: not while a trip comes back to it. [afterMs] past the trip's end, so that two of
 * them are not built by the same frame.
 */
@Composable
fun rememberBuiltAfterReturn(afterMs: Long, hero: HeroState = LocalHero.current): State<Boolean> {
    val ready = remember { mutableStateOf(hero.phase != HeroPhase.Closing) }
    LaunchedEffect(Unit) {
        if (ready.value) return@LaunchedEffect
        snapshotFlow { hero.phase }.first { it == HeroPhase.Idle || it == HeroPhase.Settled }
        delay(afterMs)
        ready.value = true
    }
    return ready
}
