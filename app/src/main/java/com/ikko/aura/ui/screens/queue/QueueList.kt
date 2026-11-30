package com.ikko.aura.ui.screens.queue

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.rememberPlayerInk
import com.ikko.aura.ui.screens.nowplaying.QUEUE_ROW_INSET
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.vibrantSubtitle
import com.ikko.aura.ui.theme.vibrantTitle
import com.ikko.aura.viewmodel.PlayerUiState
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.keyAt
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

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
    /** Greys what is behind the playing entry: heard, until it is played again (then it is the playing one). */
    dimPlayed: Boolean = true,
    /** False while the queue is still coming in under a finger: the list then must not scroll with the pull that brings it. */
    userScrollEnabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var settlingKey by remember { mutableStateOf<Any?>(null) }
    val settlingOffset = remember { androidx.compose.animation.core.Animatable(0f) }
    var edgeScrollSpeedPxPerSec by remember { mutableFloatStateOf(0f) }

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
    val titleSize = designSp(39f)
    val titleLine = designSp(47f)
    val subtitleSize = designSp(31f)
    val subtitleLine = designSp(39f)
    val titleStyle = remember(titleSize, titleLine) { QUEUE_ROW_TITLE_STYLE.copy(fontSize = titleSize, lineHeight = titleLine) }
    val subtitleStyle = remember(subtitleSize, subtitleLine) { QUEUE_ROW_SUBTITLE_STYLE.copy(fontSize = subtitleSize, lineHeight = subtitleLine) }
    val titleColor = vibrantTitle(Color.White)
    val subtitleColor = vibrantSubtitle(Color.White.copy(alpha = 0.76f))
    val handleTint = vibrantSubtitle(Color.White.copy(alpha = 0.48f))
    val accent = rememberPlayerInk()

    val upNextStart = currentIndex + 1
    val upNextCount = (queueSize - upNextStart).coerceAtLeast(0)
    val autoplayDividerAt = autoplayFrom?.takeIf { it > currentIndex }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        userScrollEnabled = userScrollEnabled,
    ) {
        // 1. History section ("DÉJÀ ÉCOUTÉS") above "EN LECTURE"
        if (currentIndex > 0) {
            item(key = "section-history", contentType = "section_header") {
                QueueSectionHeader(
                    text = "DÉJÀ ÉCOUTÉS",
                    topPadding = 2.dp,
                    bottomPadding = 6.dp,
                )
            }
            items(
                count = currentIndex,
                key = { uiState.queueKeys.keyAt(it) },
                contentType = { "queue_history_entry" },
            ) { index ->
                val track = uiState.queue[index]
                QueueTrackRow(
                    track = track,
                    titleStyle = titleStyle,
                    subtitleStyle = subtitleStyle,
                    titleColor = titleColor,
                    subtitleColor = subtitleColor,
                    onClick = { playerViewModel.jumpToQueueIndex(index) },
                    onLongClick = { onRowLongClick(track) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (dimPlayed) PLAYED_ALPHA else 1f)
                        .animateItem()
                        .semantics { stateDescription = "Déjà écouté" },
                    trailingContent = null,
                )
            }
        }

        // 2. Active track section ("EN LECTURE") — default scroll target when opening the queue
        item(key = "section-now-playing", contentType = "section_header") {
            QueueSectionHeader(
                text = "EN LECTURE",
                topPadding = if (currentIndex > 0) 10.dp else 0.dp,
                bottomPadding = 6.dp,
            )
        }
        item(key = uiState.queueKeys.keyAt(currentIndex), contentType = "queue_now_playing") {
            val track = uiState.queue[currentIndex]
            NowPlayingQueueCard(
                track = track,
                isPlaying = uiState.isPlaying,
                titleStyle = titleStyle,
                subtitleStyle = subtitleStyle,
                titleColor = titleColor,
                subtitleColor = subtitleColor,
                waveformColor = accent,
                onLongClick = { onRowLongClick(track) },
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem()
                    .semantics { stateDescription = "En cours de lecture" },
            )
        }

        // 3. Up Next section ("À SUIVRE • N TITRES")
        if (upNextCount > 0) {
            item(key = "section-up-next", contentType = "section_header") {
                val label = if (upNextCount == 1) "À SUIVRE • 1 TITRE" else "À SUIVRE • $upNextCount TITRES"
                QueueSectionHeader(
                    text = label,
                    topPadding = 12.dp,
                    bottomPadding = 4.dp,
                )
            }

            val upcomingRow: @Composable LazyItemScope.(Int) -> Unit = { index ->
                val track = uiState.queue[index]
                val itemKey = uiState.queueKeys.keyAt(index)
                val rowIndex by rememberUpdatedState(index)
                val isDragged = draggedIndex == index
                val isSettling = !isDragged && settlingKey == itemKey
                val liftScale = androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (isDragged) DRAG_SCALE else 1f,
                    animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = 500f),
                    label = "queue-lift",
                )

                QueueTrackRow(
                    track = track,
                    titleStyle = titleStyle,
                    subtitleStyle = subtitleStyle,
                    titleColor = titleColor,
                    subtitleColor = subtitleColor,
                    onClick = { playerViewModel.jumpToQueueIndex(index) },
                    onLongClick = { onRowLongClick(track) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragged || isSettling) 1f else 0f)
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
                        .then(if (isDragged || isSettling) Modifier else Modifier.animateItem())
                        .clip(ROW_SHAPE)
                        .background(if (isDragged) Color.White.copy(alpha = 0.12f) else Color.Transparent),
                    trailingContent = {
                        Icon(
                            imageVector = CupertinoIcons.DragHandle,
                            contentDescription = "Déplacer dans la file",
                            tint = handleTint,
                            modifier = Modifier
                                .size(44.dp)
                                .padding(10.dp)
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
                                        val curIdx = currentIndexNow
                                        val listIdx = listIndexOfEntry(from, curIdx, autoplayFromNow)
                                        val row = listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.index == listIdx }
                                        val rowHeight = row?.size?.takeIf { it > 0 }
                                            ?: return@detectDragGestures

                                        val steps = (dragOffset / rowHeight).roundToInt()
                                        if (steps != 0) {
                                            // Keep reordered items strictly inside "À SUIVRE" (never displacing "EN LECTURE" or history).
                                            val minTarget = (curIdx + 1).coerceAtMost(queueLastIndexNow)
                                            val to = (from + steps).coerceIn(minTarget, queueLastIndexNow)
                                            if (to != from) {
                                                playerViewModel.moveInQueue(from, to)
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                                },
                        )
                    },
                )
            }

            val splitAt = autoplayDividerAt ?: queueSize
            val manualCount = (splitAt - upNextStart).coerceAtLeast(0)
            if (manualCount > 0) {
                items(
                    count = manualCount,
                    key = { uiState.queueKeys.keyAt(upNextStart + it) },
                    contentType = { "queue_upcoming_entry" },
                ) { upcomingRow(upNextStart + it) }
            }
            if (autoplayDividerAt != null && autoplayDividerAt < queueSize) {
                item(key = "autoplay-heading", contentType = "autoplay_heading") {
                    AutoplayHeading(Modifier.animateItem())
                }
                items(
                    count = queueSize - autoplayDividerAt,
                    key = { uiState.queueKeys.keyAt(autoplayDividerAt + it) },
                    contentType = { "queue_upcoming_entry" },
                ) { upcomingRow(autoplayDividerAt + it) }
            }
        }
    }
}

@Composable
private fun QueueSectionHeader(
    text: String,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    val labelColor = vibrantSubtitle(Color.White.copy(alpha = 0.56f))
    val fontSize = designSp(28f)
    val lineHeight = designSp(34f)
    Text(
        text = text,
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize,
        lineHeight = lineHeight,
        letterSpacing = 0.05.em,
        color = labelColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = QUEUE_ROW_INSET, end = QUEUE_ROW_INSET, top = topPadding, bottom = bottomPadding),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NowPlayingQueueCard(
    track: Track,
    isPlaying: Boolean,
    titleStyle: TextStyle,
    subtitleStyle: TextStyle,
    titleColor: Color,
    subtitleColor: Color,
    waveformColor: Color,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val cleanTitle = remember(track.title) { TrackCredits.cleanTitle(track.title) }
    Row(
        modifier = modifier
            .clip(NOW_PLAYING_CARD_SHAPE)
            .background(Color.White.copy(alpha = 0.085f))
            .border(width = 0.75.dp, color = Color.White.copy(alpha = 0.10f), shape = NOW_PLAYING_CARD_SHAPE)
            .combinedClickable(onClick = {}, onLongClick = onLongClick)
            .padding(horizontal = QUEUE_ROW_INSET, vertical = 8.dp),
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
        Spacer(Modifier.width(u * 28f))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = cleanTitle,
                style = titleStyle,
                color = remember(titleColor) { ColorProducer { titleColor } },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = track.artist,
                style = subtitleStyle,
                color = remember(subtitleColor) { ColorProducer { subtitleColor } },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        AudioWaveformIndicator(
            isPlaying = isPlaying,
            color = waveformColor,
            modifier = Modifier.padding(end = 6.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueTrackRow(
    track: Track,
    titleStyle: TextStyle,
    subtitleStyle: TextStyle,
    titleColor: Color,
    subtitleColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val u = designUnit()
    val cleanTitle = remember(track.title) { TrackCredits.cleanTitle(track.title) }
    Row(
        modifier = modifier
            .pressScale(0.97f)
            .clip(ROW_SHAPE)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = 58.dp)
            .padding(start = QUEUE_ROW_INSET, end = if (trailingContent != null) 4.dp else QUEUE_ROW_INSET, top = 5.dp, bottom = 5.dp),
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
        Spacer(Modifier.width(u * 28f))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = cleanTitle,
                style = titleStyle,
                color = remember(titleColor) { ColorProducer { titleColor } },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = track.artist,
                style = subtitleStyle,
                color = remember(subtitleColor) { ColorProducer { subtitleColor } },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailingContent != null) {
            Spacer(Modifier.width(6.dp))
            trailingContent()
        }
    }
}

/**
 * 5-bar symmetrical rounded waveform indicator matching the queue mockup's "EN LECTURE" card.
 * Gently breathes when [isPlaying] is true and rests in a balanced static silhouette when paused.
 */
@Composable
private fun AudioWaveformIndicator(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val phase = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "queue-waveform")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "queue-waveform-phase",
        )
    } else {
        null
    }
    Canvas(modifier = modifier.size(width = 24.dp, height = 22.dp)) {
        val barCount = 5
        val baseHeights = floatArrayOf(0.32f, 0.62f, 0.96f, 0.66f, 0.36f)
        val phaseOffsets = floatArrayOf(0.0f, 1.3f, 2.5f, 3.8f, 5.0f)
        val strokeW = 2.6.dp.toPx()
        val usableW = (size.width - strokeW).coerceAtLeast(1f)
        val step = usableW / (barCount - 1)
        val centerY = size.height * 0.5f
        val maxHalf = (size.height - strokeW) * 0.5f
        val p = phase?.value ?: 0f
        for (i in 0 until barCount) {
            val hFrac = if (isPlaying) {
                val wave = 0.5f + 0.5f * sin(p + phaseOffsets[i])
                (baseHeights[i] * (0.52f + 0.48f * wave)).coerceIn(0.22f, 1f)
            } else {
                baseHeights[i]
            }
            val x = strokeW * 0.5f + i * step
            val halfH = maxHalf * hFrac
            drawLine(
                color = color,
                start = Offset(x, centerY - halfH),
                end = Offset(x, centerY + halfH),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * The line that sets the recommended songs apart in the queue — "Lecture automatique": what comes under it was not chosen,
 * the automatic playback of similar music added it.
 */
@Composable
private fun AutoplayHeading(modifier: Modifier = Modifier) {
    val accent = rememberPlayerInk()
    Column(modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = QUEUE_ROW_INSET)
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.10f)),
        )
        Row(
            Modifier.fillMaxWidth().padding(start = QUEUE_ROW_INSET, end = QUEUE_ROW_INSET, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(CupertinoIcons.Radio, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "Lecture automatique",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = vibrantTitle(Color.White),
                )
                Text(
                    text = "Recommandations de musique similaire",
                    style = MaterialTheme.typography.bodySmall,
                    color = vibrantSubtitle(Color.White.copy(alpha = 0.6f)),
                )
            }
        }
    }
}

/** Opacity for already-played history rows ("DÉJÀ ÉCOUTÉS"): clearly subordinate to "EN LECTURE" and "À SUIVRE". */
private const val PLAYED_ALPHA = 0.44f

/** How much the dragged row lifts off the list. */
private const val DRAG_SCALE = 1.03f

/** How close to an edge starts auto-scrolling during drag-reorder, in pixels. */
private const val EDGE_ZONE_PX = 120f
