package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.ikko.aura.data.credits.TrackCreditsStore
import com.ikko.aura.data.model.Track

/** Who is on each YouTube Music song (see [TrackCreditsStore]); null in previews and tests. */
val LocalTrackCredits = staticCompositionLocalOf<TrackCreditsStore?> { null }

/**
 * The artists [track]'s page lists, once read; null until then (and for a song of the device, whose tags say it all). Shown, the song
 * is asked for before the library's others.
 */
@Composable
fun rememberCredits(track: Track?): List<String>? {
    // Only YouTube Music tracks have remote performing-artist credits; skip LaunchedEffect + StateFlow collection
    // + derivedStateOf completely for local device tracks.
    if (track == null || !track.id.startsWith("ytm:")) return null
    val store = LocalTrackCredits.current ?: return null
    LaunchedEffect(track.id) {
        // Coalesce credit requests during rapid track spam so flicking past 20 songs doesn't queue 20 lookups.
        kotlinx.coroutines.delay(250L)
        store.want(track.id)
    }
    val allState = store.credits.collectAsStateWithLifecycle()
    // Read for this song only inside derivedStateOf: a row recomposes ONLY when its own credits arrive, not when another song's do.
    val mine by remember(track.id, allState) { derivedStateOf { allState.value[track.id] } }
    return mine
}
