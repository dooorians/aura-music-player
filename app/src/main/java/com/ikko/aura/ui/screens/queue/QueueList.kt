package com.ikko.aura.ui.screens.queue

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.zIndex
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.TrackCredits
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.LiveAudioWaveform
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.rememberPlayerInk
import com.ikko.aura.ui.components.wispGlassButton
import com.ikko.aura.ui.screens.home.darkGlass
import com.ikko.aura.ui.screens.nowplaying.QUEUE_ROW_INSET
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.vibrantSubtitle
import com.ikko.aura.ui.theme.vibrantTitle
import com.ikko.aura.ui.screens.album.rememberAlbumButtonColors
import com.ikko.aura.viewmodel.PlayerUiState
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.RepeatMode
import com.ikko.aura.viewmodel.keyAt
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val NOW_PLAYING_CARD_SHAPE = RoundedCornerShape(20.dp)
private val ROW_SHAPE = RoundedCornerShape(16.dp)
private val QUEUE_ART_SIZE = 46.dp
private val QUEUE_ROW_TITLE_STYLE = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold)
private val QUEUE_ROW_SUBTITLE_STYLE = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold)

/**
 * Structured playback queue with three clear visual tiers:
 *  1. `DÉJÀ ÉCOUTÉS` (above, reduced opacity for clean history hierarchy, reachable by scrolling up)
 *  2. `EN LECTURE` (initial open anchor: elevated translucent card with 5-bar waveform indicator)
 *  3. `À SUIVRE • N TITRES` (upcoming tracks with streamlined 3-bar drag handles and smooth reorder)
 */
@Composable
fun QueueList(
    uiState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onRowLongClick: (Track) -> Unit,
    modifier: Modifier = Modifier,
    /** When true, displays recently played tracks in reverse chronological order instead of upcoming tracks. */
    showHistory: Boolean = false,
    /** Subtle adaptive darkening tint alpha applied to clear glass buttons over bright covers. */
    adaptiveDimAlpha: Float = 0f,
    /** Greys what is behind the playing entry: heard, until it is played again (then it is the playing one). */
    dimPlayed: Boolean = true,
    /** False while the queue is still coming in under a finger: the list then must not scroll with the pull that brings it. */
    userScrollEnabled: Boolean = true,
    /** True only while the queue panel is visibly on screen (gates live audio spectrum capture and frame ticking). */
    waveformActive: Boolean = true,
    /** Called when the user selects any entry in the queue (defaults to jumping playback directly). */
    onSelectTrack: (Int) -> Unit = playerViewModel::jumpToQueueIndex,
) {
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var settlingKey by remember { mutableStateOf<Any?>(null) }
    val settlingOffset = remember { androidx.compose.animation.core.Animatable(0f) }
    val dragLiftScale = remember { androidx.compose.animation.core.Animatable(1f) }
    var edgeScrollSpeedPxPerSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(draggedIndex != null) {
        dragLiftScale.animateTo(
            targetValue = if (draggedIndex != null) DRAG_SCALE else 1f,
            animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = 500f),
        )
    }
    val reorderActive = draggedIndex != null || settlingKey != null

    // Frame-rate independent edge auto-scroll (consistent across 60 Hz and 96 Hz).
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

    val queueSize = uiState.queue.size
    if (queueSize == 0) return
    val currentIndex = uiState.queueIndex.coerceIn(0, queueSize - 1)
    val currentIndexNow by rememberUpdatedState(currentIndex)
    val queueLastIndexNow by rememberUpdatedState(queueSize - 1)

    val autoplayFrom = remember(uiState.queueKeys, uiState.autoplayKeys, currentIndex) {
        autoplayRunStart(uiState.queueKeys, uiState.autoplayKeys, currentIndex)
    }
    val autoplayFromNow by rememberUpdatedState(autoplayFrom)

    val u = designUnit()
    val artSize = u * 114f
    val artShape = AuraShapes.AlbumCover
    val titleSize = designSp(40f)
    val titleLine = designSp(48f)
    val subtitleSize = designSp(32f)
    val subtitleLine = designSp(40f)
    val titleStyle = remember(titleSize, titleLine) { QUEUE_ROW_TITLE_STYLE.copy(fontSize = titleSize, lineHeight = titleLine) }
    val subtitleStyle = remember(subtitleSize, subtitleLine) { QUEUE_ROW_SUBTITLE_STYLE.copy(fontSize = subtitleSize, lineHeight = subtitleLine) }
    val titleColor = vibrantTitle(Color.White)
    val subtitleColor = vibrantSubtitle(Color.White.copy(alpha = 0.74f))
    val titleColorProducer = remember(titleColor) { ColorProducer { titleColor } }
    val subtitleColorProducer = remember(subtitleColor) { ColorProducer { subtitleColor } }
    val handleTint = vibrantSubtitle(Color.White.copy(alpha = 0.56f))
    val accent = rememberPlayerInk()

    val upNextStart = currentIndex + 1
    val upNextCount = (queueSize - upNextStart).coerceAtLeast(0)
    val autoplayDividerAt = autoplayFrom?.takeIf { it > currentIndex }
    val buttonColors = rememberAlbumButtonColors()
    val upNextRemainingMs = remember(uiState.queue, currentIndex) {
        if (upNextStart !in uiState.queue.indices) 0L
        else (upNextStart until queueSize).sumOf { uiState.queue[it].durationMs.coerceAtLeast(0L) }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        userScrollEnabled = userScrollEnabled && draggedIndex == null,
        flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
    ) {
        // Scrollable controls & queue progress header (glides smoothly under the pinned Now Playing header when scrolling).
        item(key = "queue-controls-bar", contentType = "queue_controls_bar") {
            val pillShape = RoundedCornerShape(u * 28f)
            val tick: () -> Unit = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
            val shuffle = uiState.shuffleEnabled
            val repeatMode = uiState.repeatMode
            val autoplay = uiState.autoplaySimilar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = QUEUE_ROW_INSET)
                    .padding(top = u * 14f),
                horizontalArrangement = Arrangement.spacedBy(u * 16f),
            ) {
                QueueControlPill(
                    icon = CupertinoIcons.Shuffle,
                    contentDescription = if (shuffle) "Lecture aléatoire activée" else "Activer la lecture aléatoire",
                    active = shuffle,
                    shape = pillShape,
                    height = u * 90f,
                    iconSize = u * 42f,
                    primaryFill = buttonColors.primaryFill,
                    primaryInk = buttonColors.primaryInk,
                    inactiveTint = vibrantTitle(Color.White.copy(alpha = 0.90f)),
                    adaptiveDimAlpha = adaptiveDimAlpha,
                    onClick = {
                        tick()
                        playerViewModel.toggleShuffle()
                    },
                    modifier = Modifier.weight(1f),
                )
                QueueControlPill(
                    icon = if (repeatMode == RepeatMode.ONE) CupertinoIcons.RepeatOne else CupertinoIcons.Repeat,
                    contentDescription = when (repeatMode) {
                        RepeatMode.OFF -> "Répétition désactivée"
                        RepeatMode.ALL -> "Répéter la file"
                        RepeatMode.ONE -> "Répéter le titre"
                    },
                    active = repeatMode != RepeatMode.OFF,
                    shape = pillShape,
                    height = u * 90f,
                    iconSize = u * 42f,
                    primaryFill = buttonColors.primaryFill,
                    primaryInk = buttonColors.primaryInk,
                    inactiveTint = vibrantTitle(Color.White.copy(alpha = 0.90f)),
                    adaptiveDimAlpha = adaptiveDimAlpha,
                    onClick = {
                        tick()
                        playerViewModel.cycleRepeatMode()
                    },
                    modifier = Modifier.weight(1f),
                )
                QueueControlPill(
                    icon = CupertinoIcons.Radio,
                    contentDescription = if (autoplay) "Titres similaires activés" else "Activer les titres similaires",
                    active = autoplay,
                    shape = pillShape,
                    height = u * 90f,
                    iconSize = u * 42f,
                    primaryFill = buttonColors.primaryFill,
                    primaryInk = buttonColors.primaryInk,
                    inactiveTint = vibrantTitle(Color.White.copy(alpha = 0.90f)),
                    adaptiveDimAlpha = adaptiveDimAlpha,
                    onClick = {
                        tick()
                        playerViewModel.toggleAutoplaySimilar()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item(key = "queue-progress-header", contentType = "queue_progress_header") {
            val durLabel = formatTrackTotalDuration(upNextRemainingMs).ifEmpty { "0 min" }
            val positionLabel = if (showHistory) {
                if (currentIndex == 1) "1 titre écouté" else "$currentIndex titres écoutés"
            } else {
                "${currentIndex + 1} sur $queueSize titres"
            }
            val progressFraction = if (queueSize > 0) ((currentIndex + 1).toFloat() / queueSize.toFloat()).coerceIn(0f, 1f) else 0f
            val animatedProgress by androidx.compose.animation.core.animateFloatAsState(
                targetValue = progressFraction,
                animationSpec = androidx.compose.animation.core.tween(durationMillis = 320),
                label = "queueProgress",
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = QUEUE_ROW_INSET)
                    .padding(top = u * 22f, bottom = u * 14f),
                verticalArrangement = Arrangement.spacedBy(u * 12f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(u * 10f),
                ) {
                    Icon(
                        imageVector = CupertinoIcons.ClockFilled,
                        contentDescription = null,
                        tint = vibrantSubtitle(Color.White.copy(alpha = 0.70f)),
                        modifier = Modifier.size(u * 30f),
                    )
                    Text(
                        text = if (showHistory) "Historique" else durLabel,
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = designSp(30f),
                        color = vibrantSubtitle(Color.White.copy(alpha = 0.74f)),
                        maxLines = 1,
                    )
                    Text(
                        text = "·",
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = designSp(30f),
                        color = vibrantSubtitle(Color.White.copy(alpha = 0.50f)),
                    )
                    Text(
                        text = positionLabel,
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = designSp(30f),
                        color = vibrantSubtitle(Color.White.copy(alpha = 0.74f)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!showHistory) {
                    // Joi Tunes–inspired sleek queue progress bar.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedProgress)
                                .height(3.5.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.90f)),
                        )
                    }
                }
            }
        }
        if (showHistory) {
            // Apple Music History view: most recently played first, clean swipe-to-remove and tap-to-play.
            if (currentIndex > 0) {
                items(
                    count = currentIndex,
                    key = { offset -> uiState.queueKeys.keyAt(currentIndex - 1 - offset) },
                    contentType = { "queue_history_entry" },
                ) { offset ->
                    val index = currentIndex - 1 - offset
                    val track = uiState.queue[index]
                    val itemKey = uiState.queueKeys.keyAt(index)
                    Column(Modifier.fillMaxWidth()) {
                        SwipeToRemoveRow(
                            itemKey = itemKey,
                            onRemove = {
                                playerViewModel.removeFromQueue(index)
                            },
                        ) {
                            QueueTrackRow(
                                track = track,
                                artSize = artSize,
                                artShape = artShape,
                                titleStyle = titleStyle,
                                subtitleStyle = subtitleStyle,
                                titleColor = titleColorProducer,
                                subtitleColor = subtitleColorProducer,
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onSelectTrack(index)
                                },
                                onLongClick = { onRowLongClick(track) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (dimPlayed) PLAYED_ALPHA else 1f)
                                    .semantics { stateDescription = "Déjà écouté" },
                                trailingContent = null,
                            )
                        }
                        if (offset < currentIndex - 1) {
                            QueueRowHairline(leadingInset = QUEUE_ROW_INSET + artSize + u * 24f)
                        }
                    }
                }
            } else {
                item(key = "history-empty-card", contentType = "history_empty_card") {
                    HistoryEmptyCard()
                }
            }
        } else if (upNextCount > 0) {
            // Apple Music "À suivre" view: focused upcoming list with smooth drag-reorder handles & swipe-to-remove.
            val upcomingRow: @Composable LazyItemScope.(Int, Boolean) -> Unit = { index, showDivider ->
                val track = uiState.queue[index]
                val itemKey = uiState.queueKeys.keyAt(index)
                val rowIndex by rememberUpdatedState(index)
                val isDragged = draggedIndex == index
                val isSettling = !isDragged && settlingKey == itemKey

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(fadeInSpec = null, fadeOutSpec = null)
                        .zIndex(if (isDragged || isSettling) 1f else 0f)
                        .graphicsLayer {
                            val s = if (isDragged) dragLiftScale.value else 1f
                            scaleX = s
                            scaleY = s
                            translationY = if (isDragged) dragOffset else if (isSettling) settlingOffset.value else 0f
                        },
                ) {
                    SwipeToRemoveRow(
                        itemKey = itemKey,
                        enabled = !reorderActive,
                        onRemove = {
                            playerViewModel.removeFromQueue(rowIndex)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        QueueTrackRow(
                            track = track,
                            artSize = artSize,
                            artShape = artShape,
                            titleStyle = titleStyle,
                            subtitleStyle = subtitleStyle,
                            titleColor = titleColorProducer,
                            subtitleColor = subtitleColorProducer,
                            isDragged = isDragged,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onSelectTrack(index)
                            },
                            onLongClick = { onRowLongClick(track) },
                            modifier = Modifier.fillMaxWidth(),
                            trailingContent = {
                                Box(
                                    modifier = Modifier
                                        .size(width = u * 92f, height = u * 124f)
                                        .pointerInput(itemKey) {
                                            fun settleDrop() {
                                                val releaseOffset = dragOffset
                                                draggedIndex = null
                                                dragOffset = 0f
                                                edgeScrollSpeedPxPerSec = 0f
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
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
                                            // Immediate pointer capture on Initial pass so neither LazyColumn vertical scroll
                                            // nor SwipeToRemoveRow horizontal swipe can steal the reorder gesture.
                                            awaitEachGesture {
                                                val down = awaitFirstDown(
                                                    requireUnconsumed = false,
                                                    pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                                                )
                                                down.consume()
                                                settlingKey = null
                                                draggedIndex = rowIndex
                                                dragOffset = 0f
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                try {
                                                    while (true) {
                                                        val event = awaitPointerEvent(
                                                            pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                                                        )
                                                        val change = event.changes.firstOrNull { it.id == down.id }
                                                            ?: event.changes.firstOrNull()
                                                            ?: break
                                                        if (!change.pressed) {
                                                            change.consume()
                                                            break
                                                        }
                                                        val dy = change.positionChange().y
                                                        change.consume()
                                                        if (dy != 0f) {
                                                            dragOffset += dy
                                                            val from = draggedIndex ?: continue
                                                            val curIdx = currentIndexNow
                                                            val listIdx = upcomingListIndexOfEntry(from, curIdx, autoplayFromNow)
                                                            val row = listState.layoutInfo.visibleItemsInfo
                                                                .firstOrNull { it.index == listIdx }
                                                            val rowHeight = row?.size?.takeIf { it > 0 } ?: continue

                                                            val steps = (dragOffset / rowHeight).roundToInt()
                                                            if (steps != 0) {
                                                                val minTarget = (curIdx + 1).coerceAtMost(queueLastIndexNow)
                                                                val to = (from + steps).coerceIn(minTarget, queueLastIndexNow)
                                                                if (to != from) {
                                                                    playerViewModel.moveInQueue(from, to)
                                                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                                    dragOffset -= (to - from) * rowHeight
                                                                    draggedIndex = to
                                                                }
                                                            }

                                                            val viewport = listState.layoutInfo.viewportEndOffset
                                                            val centre = row.offset + dragOffset + rowHeight / 2f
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
                                                    }
                                                } finally {
                                                    settleDrop()
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = CupertinoIcons.DragHandle,
                                        contentDescription = "Déplacer dans la file",
                                        tint = if (isDragged) Color.White else handleTint,
                                        modifier = Modifier.size(u * 46f),
                                    )
                                }
                            },
                        )
                    }
                    if (showDivider && !isDragged) {
                        QueueRowHairline(leadingInset = QUEUE_ROW_INSET + artSize + u * 24f)
                    }
                }
            }

            val splitAt = autoplayDividerAt ?: queueSize
            val manualCount = (splitAt - upNextStart).coerceAtLeast(0)
            if (manualCount > 0) {
                items(
                    count = manualCount,
                    key = { uiState.queueKeys.keyAt(upNextStart + it) },
                    contentType = { "queue_upcoming_entry" },
                ) { upcomingRow(upNextStart + it, it < manualCount - 1) }
            }
            if (autoplayDividerAt != null && autoplayDividerAt < queueSize) {
                item(key = "autoplay-heading", contentType = "autoplay_heading") {
                    AutoplayHeading(
                        loading = uiState.autoplayLoading,
                        onRefresh = playerViewModel::refreshAutoplaySimilar,
                    )
                }
                val autoCount = queueSize - autoplayDividerAt
                items(
                    count = autoCount,
                    key = { uiState.queueKeys.keyAt(autoplayDividerAt + it) },
                    contentType = { "queue_upcoming_entry" },
                ) { upcomingRow(autoplayDividerAt + it, it < autoCount - 1) }
            } else if (uiState.autoplaySimilar && uiState.autoplayLoading) {
                item(key = "autoplay-loading", contentType = "autoplay_loading") {
                    AutoplayLoadingRow()
                }
            }
        } else if (uiState.autoplaySimilar) {
            item(key = "autoplay-empty-loading", contentType = "autoplay_loading") {
                if (uiState.autoplayLoading) {
                    AutoplayLoadingRow()
                } else {
                    AutoplayHeading(
                        loading = false,
                        onRefresh = playerViewModel::refreshAutoplaySimilar,
                    )
                }
            }
        } else {
            // End of queue with Autoplay OFF: clean Aura card inviting to enable similar-music Autoplay.
            item(key = "queue-end-card", contentType = "queue_end_card") {
                QueueEndCard(onEnableAutoplay = playerViewModel::toggleAutoplaySimilar)
            }
        }
    }
}

@Composable
private fun QueueSectionHeader(
    text: String,
    trailing: String?,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    showDivider: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = QUEUE_ROW_INSET, end = QUEUE_ROW_INSET, top = topPadding, bottom = bottomPadding),
    ) {
        if (showDivider) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(u * 1.5f)
                    .background(Color.White.copy(alpha = 0.16f)),
            )
            Spacer(Modifier.height(10.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = designSp(36f),
                lineHeight = designSp(44f),
                color = vibrantTitle(Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!trailing.isNullOrBlank()) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = trailing,
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = designSp(26f),
                    lineHeight = designSp(32f),
                    color = vibrantSubtitle(Color.White.copy(alpha = 0.62f)),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SwipeToRemoveRow(
    itemKey: Any,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val view = LocalView.current
    val u = designUnit()
    val offsetX = remember(itemKey) { androidx.compose.animation.core.Animatable(0f) }
    val collapse = remember(itemKey) { androidx.compose.animation.core.Animatable(1f) }
    var dismissing by remember(itemKey) { mutableStateOf(false) }
    var crossedThreshold by remember(itemKey) { mutableStateOf(false) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thresholdPx = with(density) { 86.dp.toPx() }
    val maxSwipePx = with(density) { 160.dp.toPx() }
    val onRemoveNow by rememberUpdatedState(onRemove)
    val enabledNow by rememberUpdatedState(enabled)
    val dismissingNow by rememberUpdatedState(dismissing)

    val armedScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (crossedThreshold) 1.12f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = 520f),
        label = "swipeArmed",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val h = (placeable.height * collapse.value).roundToInt().coerceAtLeast(0)
                layout(placeable.width, h) {
                    placeable.place(0, 0)
                }
            }
            .graphicsLayer {
                alpha = collapse.value.coerceIn(0f, 1f)
            },
    ) {
        if (offsetX.value < -1f) {
            val reveal = (-offsetX.value / thresholdPx).coerceIn(0f, 1f)
            val crimson = if (crossedThreshold) Color(0xFFFF3B30) else Color(0xFFFF453A)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .padding(horizontal = QUEUE_ROW_INSET, vertical = 4.dp)
                    .shadow(
                        elevation = (8f * reveal).dp,
                        shape = ROW_SHAPE,
                        clip = false,
                        ambientColor = Color(0xFFFF3B30).copy(alpha = 0.35f * reveal),
                        spotColor = Color(0xFFFF3B30).copy(alpha = 0.45f * reveal),
                    )
                    .clip(ROW_SHAPE)
                    .background(crimson.copy(alpha = (0.28f + 0.64f * reveal).coerceAtMost(0.95f)))
                    .border(
                        width = 0.75.dp,
                        color = Color.White.copy(alpha = 0.24f * reveal),
                        shape = ROW_SHAPE,
                    ),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    modifier = Modifier
                        .padding(end = 18.dp)
                        .graphicsLayer {
                            val s = (0.82f + 0.18f * reveal) * armedScale
                            scaleX = s
                            scaleY = s
                            alpha = (reveal * 1.35f).coerceIn(0f, 1f)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (crossedThreshold) {
                        Text(
                            text = "Retirer",
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = designSp(30f),
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                    Icon(
                        imageVector = CupertinoIcons.Delete,
                        contentDescription = "Retirer de la file",
                        tint = Color.White,
                        modifier = Modifier.size(u * 48f),
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationX = offsetX.value
                }
                // Keep pointerInput unconditionally attached so toggling `enabled` during drag-reorder
                // never detaches/cancels the child drag handle's active pointer stream!
                .pointerInput(itemKey) {
                    val rowWidthPx = size.width.toFloat().coerceAtLeast(320f)
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (!enabledNow || dismissingNow) return@detectHorizontalDragGestures
                            if (offsetX.value <= -thresholdPx) {
                                dismissing = true
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                scope.launch {
                                    offsetX.animateTo(
                                        targetValue = -rowWidthPx * 1.05f,
                                        animationSpec = androidx.compose.animation.core.tween(
                                            durationMillis = 170,
                                            easing = androidx.compose.animation.core.FastOutSlowInEasing,
                                        ),
                                    )
                                    collapse.animateTo(
                                        targetValue = 0f,
                                        animationSpec = androidx.compose.animation.core.tween(
                                            durationMillis = 160,
                                            easing = androidx.compose.animation.core.FastOutSlowInEasing,
                                        ),
                                    )
                                    onRemoveNow()
                                }
                            } else {
                                crossedThreshold = false
                                scope.launch {
                                    offsetX.animateTo(
                                        0f,
                                        androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = 460f),
                                    )
                                }
                            }
                        },
                        onDragCancel = {
                            crossedThreshold = false
                            scope.launch {
                                offsetX.animateTo(
                                    0f,
                                    androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = 460f),
                                )
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            if (!enabledNow || dismissingNow) return@detectHorizontalDragGestures
                            // Rubber-band damping past threshold for iOS tactile resistance.
                            val damping = if (offsetX.value < -thresholdPx && dragAmount < 0f) 0.35f else 1f
                            val next = (offsetX.value + dragAmount * damping).coerceIn(-maxSwipePx, 0f)
                            if (next < 0f || offsetX.value < 0f) {
                                change.consume()
                                val nowCrossed = next <= -thresholdPx
                                if (nowCrossed != crossedThreshold) {
                                    crossedThreshold = nowCrossed
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                                scope.launch { offsetX.snapTo(next) }
                            }
                        },
                    )
                },
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NowPlayingQueueCard(
    track: Track,
    isPlaying: Boolean,
    waveformActive: Boolean,
    titleStyle: TextStyle,
    subtitleStyle: TextStyle,
    titleColor: ColorProducer,
    subtitleColor: ColorProducer,
    waveformColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val cleanTitle = remember(track.title) { TrackCredits.cleanTitle(track.title) }
    val durationLabel = remember(track.durationMs) { formatSingleTrackDuration(track.durationMs) }
    val playingTitleColor = remember(waveformColor) { ColorProducer { waveformColor } }
    Row(
        modifier = modifier
            .pressScale(
                pressedScale = 0.965f,
                // The playing row has its coloured mark: no grey one over it.
                highlightAlpha = 0f,
                highlightRadius = com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS,
            )
            .clip(ROW_SHAPE)
            .background(waveformColor.copy(alpha = 0.16f))
            .combinedClickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .heightIn(min = 58.dp)
            .padding(horizontal = QUEUE_ROW_INSET, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArt(
            uri = track.artworkUri,
            contentDescription = track.album,
            shape = AuraShapes.AlbumCover,
            modifier = Modifier.size(QUEUE_ART_SIZE),
            targetSizeDp = QUEUE_ART_SIZE,
            cacheKey = track.albumId.toString(),
        )
        Spacer(Modifier.width(u * 26f))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = cleanTitle,
                style = titleStyle,
                color = playingTitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = if (durationLabel.isNotEmpty()) "${track.artist} · $durationLabel" else track.artist,
                style = subtitleStyle,
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        LiveAudioWaveform(
            color = waveformColor,
            isPlaying = isPlaying,
            active = waveformActive,
            width = 24.dp,
            height = 18.dp,
            barWidth = 2.6.dp,
            modifier = Modifier.padding(end = 6.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueTrackRow(
    track: Track,
    artSize: androidx.compose.ui.unit.Dp,
    artShape: RoundedCornerShape,
    titleStyle: TextStyle,
    subtitleStyle: TextStyle,
    titleColor: ColorProducer,
    subtitleColor: ColorProducer,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDragged: Boolean = false,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val u = designUnit()
    val cleanTitle = remember(track.title) { TrackCredits.cleanTitle(track.title) }
    val durationLabel = remember(track.durationMs) { formatSingleTrackDuration(track.durationMs) }
    val durationColor = vibrantSubtitle(Color.White.copy(alpha = 0.56f))
    Row(
        modifier = modifier
            .heightIn(min = u * 148f)
            .padding(
                start = QUEUE_ROW_INSET,
                end = if (trailingContent != null) 2.dp else QUEUE_ROW_INSET,
                top = u * 6f,
                bottom = u * 6f,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Unified Aura selection highlight (same 16 dp / 0.10 alpha indicator for both drag-reorder and press/long-press,
        // strictly on the track content — with padding inside clip(ROW_SHAPE) so ROW_SHAPE never clips AlbumArt's 8.dp corners!).
        Row(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (isDragged) {
                        Modifier
                            .clip(ROW_SHAPE)
                            .background(Color.White.copy(alpha = com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA))
                    } else {
                        Modifier
                    },
                )
                .pressScale(
                    pressedScale = 0.965f,
                    highlightAlpha = com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA,
                    highlightRadius = com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS,
                    highlightInsetY = 1.dp,
                )
                .clip(ROW_SHAPE)
                .combinedClickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
                .padding(horizontal = u * 8f, vertical = u * 6f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumArt(
                uri = track.artworkUri,
                contentDescription = track.album,
                shape = artShape,
                modifier = Modifier.size(artSize).clip(artShape),
                targetSizeDp = artSize,
                cacheKey = track.albumId.toString(),
            )
            Spacer(Modifier.width(u * 24f))
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = cleanTitle,
                    style = titleStyle,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = track.artist,
                    style = subtitleStyle,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (durationLabel.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = durationLabel,
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = designSp(29f),
                    color = durationColor,
                    maxLines = 1,
                )
            }
        }
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

@Composable
private fun QueueControlPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    shape: androidx.compose.foundation.shape.CornerBasedShape,
    height: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    primaryFill: Color,
    primaryInk: Color,
    inactiveTint: Color,
    adaptiveDimAlpha: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(height)
            .wispGlassButton(
                shape = shape,
                onClick = onClick,
                flat = active,
                flatFill = primaryFill,
                clear = !active,
                tint = if (active) null else Color.Black,
                tintAlpha = if (active) 0f else adaptiveDimAlpha,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) primaryInk else inactiveTint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * The line that sets the recommended songs apart in the queue — "Lecture automatique":
 * unified with Aura typography, 1.5u hairline divider, and a clear Liquid Glass refresh button.
 */
@Composable
private fun AutoplayHeading(
    loading: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val accent = rememberPlayerInk()
    Column(modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = QUEUE_ROW_INSET)
                .height(u * 1.5f)
                .background(Color.White.copy(alpha = 0.16f)),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = QUEUE_ROW_INSET, end = QUEUE_ROW_INSET, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(CupertinoIcons.Radio, contentDescription = null, tint = accent, modifier = Modifier.size(u * 40f))
            Spacer(Modifier.width(u * 20f))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Lecture automatique",
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = designSp(34f),
                    lineHeight = designSp(40f),
                    color = vibrantTitle(Color.White),
                )
                Text(
                    text = if (loading) "Recherche de titres similaires…" else "Titres similaires",
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = designSp(26f),
                    lineHeight = designSp(32f),
                    color = vibrantSubtitle(Color.White.copy(alpha = 0.62f)),
                )
            }
            if (loading) {
                CircularProgressIndicator(
                    color = accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(u * 40f),
                )
            } else {
                Box(
                    Modifier
                        .size(u * 76f)
                        .wispGlassButton(CircleShape, onClick = onRefresh, clear = true),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        CupertinoIcons.Refresh,
                        contentDescription = "Renouveler les titres similaires",
                        tint = accent,
                        modifier = Modifier.size(u * 36f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoplayLoadingRow(modifier: Modifier = Modifier) {
    val u = designUnit()
    val accent = rememberPlayerInk()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = QUEUE_ROW_INSET, vertical = 14.dp)
            .clip(ROW_SHAPE)
            .darkGlass(ROW_SHAPE, u * 1.5f)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(
            color = accent,
            strokeWidth = 2.dp,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = "Recherche de titres similaires…",
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = designSp(30f),
            color = vibrantSubtitle(Color.White.copy(alpha = 0.78f)),
        )
    }
}

@Composable
private fun QueueRowHairline(leadingInset: androidx.compose.ui.unit.Dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = leadingInset, end = QUEUE_ROW_INSET)
            .height(0.5.dp)
            .background(Color.White.copy(alpha = 0.09f)),
    )
}

@Composable
private fun HistoryEmptyCard(modifier: Modifier = Modifier) {
    val u = designUnit()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = QUEUE_ROW_INSET, vertical = 14.dp)
            .clip(NOW_PLAYING_CARD_SHAPE)
            .darkGlass(NOW_PLAYING_CARD_SHAPE, u * 1.5f)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "Aucun titre écouté récemment",
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = designSp(34f),
            color = vibrantTitle(Color.White),
        )
        Text(
            text = "Les morceaux précédents de cette file apparaîtront ici.",
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = designSp(28f),
            lineHeight = designSp(36f),
            color = vibrantSubtitle(Color.White.copy(alpha = 0.68f)),
        )
    }
}

@Composable
private fun QueueEndCard(onEnableAutoplay: () -> Unit, modifier: Modifier = Modifier) {
    val u = designUnit()
    val accent = rememberPlayerInk()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = QUEUE_ROW_INSET, vertical = 14.dp)
            .clip(NOW_PLAYING_CARD_SHAPE)
            .darkGlass(NOW_PLAYING_CARD_SHAPE, u * 1.5f)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Fin de la file d'attente",
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = designSp(34f),
            color = vibrantTitle(Color.White),
        )
        Text(
            text = "Active la lecture automatique pour enchaîner des titres similaires sans coupure.",
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = designSp(28f),
            lineHeight = designSp(36f),
            color = vibrantSubtitle(Color.White.copy(alpha = 0.68f)),
        )
        Row(
            modifier = Modifier
                .padding(top = 2.dp)
                .wispGlassButton(RoundedCornerShape(50), onClick = onEnableAutoplay, clear = true)
                .padding(horizontal = u * 28f, vertical = u * 16f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(u * 12f),
        ) {
            Icon(CupertinoIcons.Radio, contentDescription = null, tint = accent, modifier = Modifier.size(u * 34f))
            Text(
                text = "Activer les titres similaires",
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = designSp(28f),
                color = vibrantTitle(Color.White),
            )
        }
    }
}

private fun formatSingleTrackDuration(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalSec = (durationMs / 1000L).toInt()
    val min = totalSec / 60
    val sec = totalSec % 60
    return "$min:${sec.toString().padStart(2, '0')}"
}

private fun formatTrackTotalDuration(totalMs: Long): String {
    val totalMin = (totalMs / 60_000L).toInt()
    if (totalMin <= 0) return ""
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h} h ${m.toString().padStart(2, '0')}" else "$m min"
}

/** Opacity for already-played history rows ("DÉJÀ ÉCOUTÉS"): clearly subordinate to "EN LECTURE" and "À SUIVRE". */
private const val PLAYED_ALPHA = 0.44f

/** How much the dragged row lifts off the list. */
private const val DRAG_SCALE = 1.03f

/** How close to an edge starts auto-scrolling during drag-reorder, in pixels. */
private const val EDGE_ZONE_PX = 120f
