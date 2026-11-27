package com.ikko.aura.ui.screens.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ikko.aura.data.model.Track
import com.ikko.aura.ui.components.TrackListItem
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.PlayerUiState
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.ui.screens.nowplaying.QUEUE_ROW_INSET
import com.ikko.aura.viewmodel.keyAt
import kotlin.math.roundToInt

/**
 * The whole queue as one list: tap to play that entry, drag the handle to move it, the cross to drop it.
 * The player's "À suivre" panel — the viewmodel's queue is the only copy.
 */
@Composable
fun QueueList(
    uiState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onRowLongClick: (Track) -> Unit,
    modifier: Modifier = Modifier,
    /** Greys what is behind the playing entry: heard, until it is played again (then it is the playing one). */
    dimPlayed: Boolean = false,
    /** False while the queue is still coming in under a finger: the list then must not scroll with the pull that brings it. */
    userScrollEnabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // The row under the finger, and how far it has been dragged from where it sits. The
    // index moves with the row rather than staying where the drag began: each swap re-homes
    // it, which is what lets one long drag cross several rows instead of only ever one.
    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var settlingKey by remember { mutableStateOf<Any?>(null) }
    val settlingOffset = remember { androidx.compose.animation.core.Animatable(0f) }
    var edgeScrollSpeedPxPerSec by remember { mutableFloatStateOf(0f) }

    // Frame-rate independent edge auto-scroll (consistent across 60 Hz and 90 Hz).
    LaunchedEffect(edgeScrollSpeedPxPerSec != 0f) {
        if (edgeScrollSpeedPxPerSec == 0f) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    listState.dispatchRawDelta(edgeScrollSpeedPxPerSec * dtSec)
                }
                lastNanos = now
            }
        }
    }

    // Where the songs the automatic playback of similar music added begin: a heading stands in front of them (and takes a place in the list of its own).
    val autoplayFrom = remember(uiState.queueKeys, uiState.autoplayKeys, uiState.queueIndex) {
        autoplayRunStart(uiState.queueKeys, uiState.autoplayKeys, uiState.queueIndex)
    }
    val autoplayFromNow by rememberUpdatedState(autoplayFrom)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        userScrollEnabled = userScrollEnabled,
    ) {
        val queueRow: @Composable LazyItemScope.(Int) -> Unit = { index ->
            val track = uiState.queue[index]
            val itemKey = uiState.queueKeys.keyAt(index)
            // The row's position as it is now: the drag below outlives the moves it makes, and its gesture block is
            // keyed on the entry, not on where the entry was when the block was made.
            val rowIndex by rememberUpdatedState(index)
            val isCurrent = index == uiState.queueIndex
            val isDragged = draggedIndex == index
            val isSettling = !isDragged && settlingKey == itemKey
            val isPlayed = dimPlayed && index < uiState.queueIndex
            val liftScale = androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (isDragged) DRAG_SCALE else 1f,
                animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = 500f),
                label = "queue-lift",
            )

            TrackListItem(
                track = track,
                onClick = { playerViewModel.jumpToQueueIndex(index) },
                onLongClick = { onRowLongClick(track) },
                artSize = 52.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    // Lifted above its neighbours while it moves, so it slides over them
                    // rather than being clipped between two of them.
                    .zIndex(if (isDragged || isSettling) 1f else 0f)
                    .alpha(if (isPlayed) PLAYED_ALPHA else 1f)
                    .graphicsLayer {
                        val s = liftScale.value
                        scaleX = s
                        scaleY = s
                        translationY = when {
                            isDragged -> dragOffset
                            isSettling -> settlingOffset.value
                            else -> 0f
                        }
                    }
                    // The rows being displaced animate into their new places; the one being
                    // dragged must not, or it would fight the finger for its position.
                    .then(if (isDragged || isSettling) Modifier else Modifier.animateItem())
                    .clip(AuraShapes.SquircleSmall)
                    .background(
                        when {
                            isDragged -> AuraColors.GlassBorder
                            isCurrent -> AuraColors.GlassFill
                            else -> AuraColors.Black.copy(alpha = 0f)
                        },
                    )
                    // The playing entry is told apart by its fill, and by a state for readers.
                    .semantics {
                        if (isCurrent) stateDescription = "En cours de lecture" else if (isPlayed) stateDescription = "Déjà écouté"
                    }
                    .padding(horizontal = 8.dp),
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = CupertinoIcons.DragHandle,
                            contentDescription = "Déplacer dans la file",
                            tint = AuraColors.TextTertiary,
                            modifier = Modifier
                                .size(48.dp)
                                .padding(12.dp)
                                // A handle rather than a long press on the row: the row's own
                                // tap already means "play this", and a queue is a thing you
                                // scroll, so a drag starting anywhere on it would fight the
                                // list for every gesture.
                                .pointerInput(itemKey) {
                                    fun settleDrop() {
                                        val releaseOffset = dragOffset
                                        draggedIndex = null
                                        dragOffset = 0f
                                        edgeScrollSpeedPxPerSec = 0f
                                        if (kotlin.math.abs(releaseOffset) > 0.5f) {
                                            settlingKey = itemKey
                                            scope.launch {
                                                settlingOffset.snapTo(releaseOffset)
                                                settlingOffset.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = androidx.compose.animation.core.spring(
                                                        dampingRatio = 0.85f,
                                                        stiffness = 550f,
                                                        visibilityThreshold = 0.5f,
                                                    ),
                                                )
                                                if (settlingKey == itemKey) settlingKey = null
                                            }
                                        }
                                    }
                                    detectDragGestures(
                                        onDragStart = {
                                            settlingKey = null
                                            draggedIndex = rowIndex
                                            dragOffset = 0f
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDragEnd = { settleDrop() },
                                        onDragCancel = { settleDrop() },
                                    ) { change, drag ->
                                        change.consume()
                                        dragOffset += drag.y
                                        val from = draggedIndex ?: return@detectDragGestures
                                        val row = listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.index == listIndexOfEntry(from, autoplayFromNow) }
                                        val rowHeight = row?.size?.takeIf { it > 0 }
                                            ?: return@detectDragGestures

                                        // Past half a row in either direction is a swap. Done
                                        // in whole rows rather than by hit-testing centres so
                                        // a fast drag that outruns a frame still lands right.
                                        val steps = (dragOffset / rowHeight).roundToInt()
                                        if (steps != 0) {
                                            val to = (from + steps)
                                                .coerceIn(0, uiState.queue.lastIndex)
                                            if (to != from) {
                                                playerViewModel.moveInQueue(from, to)
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                dragOffset -= (to - from) * rowHeight
                                                draggedIndex = to
                                            }
                                        }

                                        val viewport = listState.layoutInfo.viewportEndOffset
                                        val centre = (row.offset + dragOffset + rowHeight / 2f)
                                        edgeScrollSpeedPxPerSec = when {
                                            centre < EDGE_ZONE_PX -> {
                                                val ratio = ((EDGE_ZONE_PX - centre) / EDGE_ZONE_PX).coerceIn(0f, 1f)
                                                -850f * ratio
                                            }
                                            centre > viewport - EDGE_ZONE_PX -> {
                                                val ratio = ((centre - (viewport - EDGE_ZONE_PX)) / EDGE_ZONE_PX).coerceIn(0f, 1f)
                                                850f * ratio
                                            }
                                            else -> 0f
                                        }
                                    }
                                },
                        )
                        IconButton(onClick = { playerViewModel.removeFromQueue(index) }) {
                            Icon(CupertinoIcons.Close, contentDescription = "Retirer", tint = AuraColors.TextTertiary)
                        }
                    }
                },
            )
        }
        val before = autoplayFrom ?: uiState.queue.size
        items(count = before, key = { uiState.queueKeys.keyAt(it) }, contentType = { "queue_entry" }) { queueRow(it) }
        if (autoplayFrom != null) {
            item(key = "autoplay-heading", contentType = "autoplay_heading") { AutoplayHeading(Modifier.animateItem()) }
            items(
                count = uiState.queue.size - autoplayFrom,
                key = { uiState.queueKeys.keyAt(autoplayFrom + it) },
                contentType = { "queue_entry" },
            ) { queueRow(autoplayFrom + it) }
        }
    }
}

/**
 * The line that sets the recommended songs apart in the queue — "Lecture automatique": what comes under it was not chosen, the automatic playback of similar music added it.
 * Its text starts where the rows' covers do.
 */
@Composable
private fun AutoplayHeading(modifier: Modifier = Modifier) {
    val accent = com.ikko.aura.ui.components.rememberPlayerAccent()
    Column(modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(AuraColors.GlassFill))
        Row(
            Modifier.fillMaxWidth().padding(start = QUEUE_ROW_INSET, end = QUEUE_ROW_INSET, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(CupertinoIcons.Radio, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "Lecture automatique",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = com.ikko.aura.ui.theme.vibrantTitle(Color.White),
                )
                Text(
                    text = "Recommandations de musique similaire",
                    style = MaterialTheme.typography.bodySmall,
                    color = com.ikko.aura.ui.theme.vibrantSubtitle(Color.White.copy(alpha = 0.6f)),
                )
            }
        }
    }
}

/** How faint a row already played is drawn. */
private const val PLAYED_ALPHA = 0.4f

/** How much the dragged row lifts off the list. */
private const val DRAG_SCALE = 1.03f

/** How close to an edge starts scrolling, and how fast, in pixels. */
private const val EDGE_ZONE_PX = 120f
private const val EDGE_SPEED_PX = 14f
