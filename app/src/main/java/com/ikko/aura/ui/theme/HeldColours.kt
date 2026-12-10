package com.ikko.aura.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Les couleurs du morceau (l'encre, le thème de la page, celui du morceau joué, le fond) pour une partie de l'écran qui ne se voit pas : tant que
 * [hidden], elle ne les prend qu'une fois que le morceau ne change plus depuis [settleMs]. À chaque « suivant » d'un enchaînement, tout ce qui
 * les lit se recomposait pour rien (la file fermée, sous le lecteur). Visible, elle a toujours les couleurs du moment, dès l'image où elle
 * apparaît.
 */
@Composable
fun HeldColoursWhileHidden(hidden: Boolean, settleMs: Long = HIDDEN_SETTLE_MS, content: @Composable () -> Unit) {
    val liveInk = LocalVibrantInk.current
    val livePage = LocalPageTheme.current
    val livePlaying = LocalNowPlayingTheme.current
    val liveMesh = LocalNowPlayingMesh.current
    val heldPage = remember { mutableStateOf(Snapshot.withoutReadObservation { livePage.value }) }
    val heldPlaying = remember { mutableStateOf(Snapshot.withoutReadObservation { livePlaying.value }) }
    val heldMesh = remember { mutableStateOf(Snapshot.withoutReadObservation { liveMesh.value }) }
    val heldInk = remember { mutableStateOf(liveInk) }
    // Visible : à jour dans cette composition même (ce qu'elle compose ensuite lit les nouvelles valeurs). Cachée : rien n'est lu ici.
    if (!hidden) {
        heldInk.value = liveInk
        heldPage.value = livePage.value
        heldPlaying.value = livePlaying.value
        heldMesh.value = liveMesh.value
    }
    val liveInkState = rememberUpdatedState(liveInk)
    LaunchedEffect(hidden, livePage, livePlaying, liveMesh) {
        if (!hidden) return@LaunchedEffect
        snapshotFlow { HeldValues(liveInkState.value, livePage.value, livePlaying.value, liveMesh.value) }.collectLatest { v ->
            delay(settleMs)
            heldInk.value = v.ink
            heldPage.value = v.page
            heldPlaying.value = v.playing
            heldMesh.value = v.mesh
        }
    }
    CompositionLocalProvider(
        LocalVibrantInk provides heldInk.value,
        LocalPageTheme provides heldPage,
        LocalNowPlayingTheme provides heldPlaying,
        LocalNowPlayingMesh provides heldMesh,
        content = content,
    )
}

private data class HeldValues(
    val ink: VibrantInk?,
    val page: com.ikko.aura.ui.components.AlbumTheme?,
    val playing: com.ikko.aura.ui.components.AlbumTheme,
    val mesh: List<androidx.compose.ui.graphics.Color>,
)

/** How long a hidden part waits for the song to stop changing before it takes its colours (a run of « suivant » is ~150 ms a press). */
const val HIDDEN_SETTLE_MS = 600L
