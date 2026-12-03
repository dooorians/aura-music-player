package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ikko.aura.ui.components.LocalAuraBackdrop
import com.ikko.aura.ui.components.LocalMeshBackdrop
import com.ikko.aura.ui.components.LocalWispBackdrop
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.wispGlass
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.SourceOrderViewModel
import kotlin.math.roundToInt

/**
 * Source priority screen matching every other Settings page: native [SettingsHeader],
 * light-frosted [wispGlass] rows, Aura Ink typography, and staggered Hero rise.
 */
@Composable
fun SourceOrderScreen(viewModel: SourceOrderViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val u = designUnit()
    val ink = rememberListInk()
    val accent = settingsAccent()
    val pageKey = rememberSettingsPageKey()
    val glassBackdrop = LocalMeshBackdrop.current ?: LocalWispBackdrop.current ?: LocalAuraBackdrop.current
    val rowShape = remember(u) { RoundedCornerShape(u * 32f) }
    val rise = remember { SettingsRise() }

    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val listState = rememberLazyListState()

    CompositionLocalProvider(LocalSettingsRise provides rise) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().settingsPageBody(),
            contentPadding = PaddingValues(bottom = LocalPlayerPillHeight.current + u * 64f),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
        ) {
            item(key = "source_order_header", contentType = "header") {
                SettingsHeader(
                    title = "Priorité",
                    subtitle = "Glisse les sources pour définir leur ordre",
                    onBack = {},
                )
            }
            item(key = "source_order_spacer", contentType = "spacer") {
                Spacer(Modifier.height(u * 12f))
            }
            itemsIndexed(entries, key = { _, entry -> entry.id }, contentType = { _, _ -> "source" }) { index, entry ->
                val isDragged = draggedIndex == index
                val brightAccent = remember(accent) { lerp(accent, Color.White, 0.35f) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(u * 22f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = u * 40f, vertical = u * 10f)
                        .heroRise(index + 1)
                        .heroRipple(pageKey = pageKey)
                        .zIndex(if (isDragged) 2f else 0f)
                        .graphicsLayer {
                            if (isDragged) {
                                translationY = dragOffset
                                scaleX = 1.03f
                                scaleY = 1.03f
                            }
                        }
                        .then(if (isDragged) Modifier else Modifier.animateItem())
                        .wispGlass(
                            shape = rowShape,
                            backdrop = glassBackdrop,
                            tint = Color.White,
                            tintAlpha = if (isDragged) 0.16f else 0.085f,
                        )
                        .clip(rowShape)
                        .padding(horizontal = u * 30f, vertical = u * 24f),
                ) {
                    Text(
                        text = "${index + 1}",
                        color = if (index == 0 && entry.enabled) brightAccent else ink.secondary,
                        style = TextStyle(
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = designSp(36f),
                            lineHeight = designSp(44f),
                            fontFeatureSettings = TABULAR_NUMBERS,
                        ),
                        modifier = Modifier.width(u * 46f),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.name,
                            color = if (entry.enabled) ink.title else ink.secondary,
                            style = TextStyle(
                                fontFamily = AuraFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = designSp(40f),
                                lineHeight = designSp(48f),
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (entry.enabled) entry.detail else "${entry.detail} · désactivée",
                            color = ink.secondary,
                            style = TextStyle(
                                fontFamily = AuraFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = designSp(30f),
                                lineHeight = designSp(38f),
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .pointerInput(entry.id) {
                                detectDragGestures(
                                    onDragStart = {
                                        draggedIndex = index
                                        dragOffset = 0f
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragEnd = { draggedIndex = null; dragOffset = 0f },
                                    onDragCancel = { draggedIndex = null; dragOffset = 0f },
                                ) { change, drag ->
                                    change.consume()
                                    dragOffset += drag.y
                                    val from = draggedIndex ?: return@detectDragGestures
                                    // Header is item 0, spacer is item 1, so entry `from` is item `from + 2`.
                                    val rowHeight = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == from + 2 }?.size?.toFloat()
                                        ?: return@detectDragGestures
                                    val steps = (dragOffset / rowHeight).roundToInt()
                                    if (steps != 0) {
                                        val to = (from + steps).coerceIn(0, entries.lastIndex)
                                        if (to != from) {
                                            viewModel.move(from, to)
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            dragOffset -= (to - from) * rowHeight
                                            draggedIndex = to
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = CupertinoIcons.DragHandle,
                            contentDescription = "Déplacer",
                            tint = Color.White.copy(alpha = if (isDragged) 0.92f else 0.56f),
                            modifier = Modifier.size(u * 44f),
                        )
                    }
                }
            }
        }
    }
}
