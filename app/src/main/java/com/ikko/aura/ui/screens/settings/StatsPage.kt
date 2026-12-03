package com.ikko.aura.ui.screens.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.rememberArtistImage
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.HeroPhase
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.rememberPlayerAccent
import com.ikko.aura.ui.components.wispGlass
import com.ikko.aura.ui.screens.artist.ArtistAlbumCard
import com.ikko.aura.ui.screens.library.LibraryListRow
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.GenreStat
import com.ikko.aura.viewmodel.ListeningStatsCalculator
import com.ikko.aura.viewmodel.ListeningStatsViewModel
import com.ikko.aura.viewmodel.PeriodStatsSnapshot
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.RankedArtistStat
import com.ikko.aura.viewmodel.StatsBucket
import com.ikko.aura.viewmodel.StatsPeriod
import com.ikko.aura.viewmodel.TimeSlotStat
import com.ikko.aura.viewmodel.rememberAlbumTracks
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.abs
import kotlin.math.roundToInt

private val STATS_CARD_SHAPE = RoundedCornerShape(16.dp)
private val GRAPH_REVEAL_EASE = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private const val TOP_TRACKS_SHOWN = 5

/**
 * Translucent listening statistics screen opened from Bibliothèque's top-left folder.
 *
 * Leads with an interactive frosted-glass spline graph over the live EctoMesh aurora,
 * followed by streak/rhythm KPI tiles, Top Artistes, Top Titres, Top Albums, and Rythme & Genres.
 */
@Composable
internal fun StatsPage(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    statsViewModel: ListeningStatsViewModel = hiltViewModel(),
) {
    val ui by statsViewModel.uiState.collectAsStateWithLifecycle()
    var period by rememberSaveable { mutableStateOf(StatsPeriod.WEEK) }
    val snap = ui.forPeriod(period)

    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val hero = LocalHero.current
    val accent = rememberPlayerAccent()
    val ink = rememberListInk()
    val tracksOf = rememberAlbumTracks()

    val nowPlayingState = remember(playerViewModel) {
        playerViewModel.uiState.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = playerViewModel.uiState.value.let { it.currentTrack?.id to it.isPlaying },
    )
    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }

    val periodSubtitle = when {
        !ui.loaded -> "Chargement…"
        snap.listenCount == 0 -> "Aucune écoute sur cette période"
        else -> "${snap.listenCount} écoute${if (snap.listenCount > 1) "s" else ""} · ${snap.uniqueTracks} titre${if (snap.uniqueTracks > 1) "s" else ""}"
    }

    GradientScreenScaffold(applyStatusBarInset = false) {
        MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().settingsPageBody(),
                contentPadding = PaddingValues(bottom = LocalPlayerPillHeight.current + u * 64f),
            ) {
                item(key = "stats_header", contentType = "header") {
                    SettingsHeader(
                        title = "Statistiques",
                        subtitle = periodSubtitle,
                        onBack = {},
                    )
                }

                item(key = "stats_period_switch", contentType = "switch") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = u * 40f)
                            .padding(top = u * 16f, bottom = u * 22f)
                            .heroRise(1),
                    ) {
                        PeriodGlassSwitch(
                            selected = period,
                            onSelect = { period = it },
                            accent = accent,
                        )
                    }
                }

                item(key = "stats_hero_graph", contentType = "hero_graph") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = u * 40f)
                            .heroRise(2),
                    ) {
                        HeroTranslucentGraphCard(
                            snap = snap,
                            accent = accent,
                        )
                    }
                }

                item(key = "stats_kpi_row", contentType = "kpi_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = u * 40f)
                            .padding(top = u * 22f)
                            .heroRise(3),
                        horizontalArrangement = Arrangement.spacedBy(u * 20f),
                    ) {
                        KpiGlassTile(
                            value = "${snap.streakDays} j",
                            label = "Série",
                            accent = accent,
                            modifier = Modifier.weight(1f),
                        )
                        KpiGlassTile(
                            value = snap.peakSlotLabel,
                            label = if (snap.peakHourLabel.isNotEmpty()) "Pic · ${snap.peakHourLabel}" else "Pic horaire",
                            accent = accent,
                            modifier = Modifier.weight(1f),
                        )
                        KpiGlassTile(
                            value = snap.completionPercent?.let { "$it %" } ?: "—",
                            label = "En entier",
                            accent = accent,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (ui.loaded && snap.listenCount == 0 && snap.topTracks.isEmpty()) {
                    item(key = "stats_empty", contentType = "empty") {
                        TranslucentGlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = u * 40f)
                                .padding(top = u * 28f)
                                .heroRise(4),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = u * 36f, vertical = u * 40f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(
                                    CupertinoIcons.ChartBar,
                                    contentDescription = null,
                                    tint = accent.copy(alpha = 0.8f),
                                    modifier = Modifier.size(u * 76f),
                                )
                                Spacer(Modifier.height(u * 18f))
                                Text(
                                    text = "Tes statistiques apparaîtront ici",
                                    color = ink.title,
                                    fontFamily = AuraFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = designSp(36f),
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(u * 8f))
                                Text(
                                    text = "Lance quelques morceaux pour voir ta courbe d'écoute, tes artistes et ton rythme.",
                                    color = ink.secondary,
                                    fontFamily = AuraFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = designSp(30f),
                                    lineHeight = designSp(40f),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                if (snap.topArtists.isNotEmpty()) {
                    item(key = "stats_artists_title", contentType = "section_title") {
                        StatsSectionTitle("Top Artistes", rise = 4, pageKey = pageKey)
                    }
                    item(key = "stats_artists_row", contentType = "artists_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = u * 40f),
                            horizontalArrangement = Arrangement.spacedBy(u * 26f),
                            modifier = Modifier.heroRise(5),
                        ) {
                            itemsIndexed(
                                snap.topArtists,
                                key = { _, a -> "artist:${a.name}" },
                                contentType = { _, _ -> "artist_card" },
                            ) { index, artist ->
                                TopArtistBubble(
                                    artist = artist,
                                    rank = index + 1,
                                    accent = accent,
                                    pageKey = pageKey,
                                    onClick = {
                                        if (hero.phase == HeroPhase.Closing) return@TopArtistBubble
                                        val route = if (artist.localArtistId != null) {
                                            AuraDestination.ArtistPattern.route(artist.localArtistId.toString())
                                        } else {
                                            AuraDestination.YtmArtistPattern.route(artist.name)
                                        }
                                        navController.navigate(route)
                                    },
                                )
                            }
                        }
                    }
                }

                if (snap.topTracks.isNotEmpty()) {
                    item(key = "stats_tracks_title", contentType = "section_title") {
                        StatsSectionTitle("Top Titres", rise = 5, pageKey = pageKey)
                    }
                    val topQueue = snap.topTracks.map { it.track }
                    itemsIndexed(
                        snap.topTracks.take(TOP_TRACKS_SHOWN),
                        key = { _, item -> "top_track:${item.track.id}" },
                        contentType = { _, _ -> "track" },
                    ) { index, item ->
                        val track = item.track
                        Box(
                            Modifier
                                .heroRipple(pageKey = pageKey)
                                .heroRise(index + 6, rows = true)
                                .padding(horizontal = u * 40f),
                        ) {
                            val isPlayingTrack by remember(track.id) { derivedStateOf { nowPlayingProvider().first == track.id } }
                            val isPlayingAudio by remember(track.id) {
                                derivedStateOf { nowPlayingProvider().let { it.first == track.id && it.second } }
                            }
                            val trailing = remember(item.listenCount, item.playedMs) {
                                "${item.listenCount}× · ${ListeningStatsCalculator.formatListeningTime(item.playedMs)}"
                            }
                            LibraryListRow(
                                coverUri = track.artworkUri,
                                coverKey = track.albumId.toString(),
                                coverDescription = track.album,
                                title = remember(track.title) { com.ikko.aura.reco.TrackCredits.cleanTitle(track.title) },
                                subtitle = track.artist,
                                trailingText = trailing,
                                playing = isPlayingTrack,
                                isPlayingAudio = isPlayingAudio,
                                accent = accent,
                                compact = false,
                                onClick = {
                                    if (hero.phase != HeroPhase.Closing) {
                                        playerViewModel.playQueue(topQueue, index)
                                    }
                                },
                                onLongClick = {
                                    if (hero.phase != HeroPhase.Closing) {
                                        menu.show(track)
                                    }
                                },
                            )
                        }
                    }
                }

                if (snap.topAlbums.isNotEmpty()) {
                    item(key = "stats_albums_title", contentType = "section_title") {
                        StatsSectionTitle("Top Albums", rise = 6, pageKey = pageKey)
                    }
                    item(key = "stats_albums_row", contentType = "albums_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = u * 40f),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.heroRise(7),
                        ) {
                            itemsIndexed(
                                snap.topAlbums,
                                key = { _, a -> "album:${a.album.id}" },
                                contentType = { _, _ -> "album_card" },
                            ) { index, item ->
                                ArtistAlbumCard(
                                    album = item.album,
                                    index = index + 1,
                                    artistHeroKey = pageKey,
                                    navController = navController,
                                    subtitle = ListeningStatsCalculator.formatListeningTime(item.playedMs),
                                    onLongClick = { menu.show(statsAlbumTarget(item.album, tracksOf)) },
                                )
                            }
                        }
                    }
                }

                if (snap.timeOfDay.isNotEmpty() || snap.topGenres.isNotEmpty()) {
                    item(key = "stats_rhythm_title", contentType = "section_title") {
                        StatsSectionTitle("Rythme & Genres", rise = 7, pageKey = pageKey)
                    }
                    item(key = "stats_rhythm_card", contentType = "rhythm_card") {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = u * 40f)
                                .heroRise(8),
                        ) {
                            RhythmAndGenresCard(
                                timeOfDay = snap.timeOfDay,
                                topGenres = snap.topGenres,
                                accent = accent,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Shared translucent frosted card matching Aura Ink's 16 dp wispGlass language over the live EctoMesh. */
@Composable
private fun TranslucentGlassCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .wispGlass(STATS_CARD_SHAPE)
            .clip(STATS_CARD_SHAPE)
            .background(Color.Black.copy(alpha = 0.14f))
            .border(
                width = 0.75.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.04f),
                    ),
                ),
                shape = STATS_CARD_SHAPE,
            ),
    ) {
        content()
    }
}

@Composable
private fun PeriodGlassSwitch(
    selected: StatsPeriod,
    onSelect: (StatsPeriod) -> Unit,
    accent: Color,
) {
    val u = designUnit()
    val periods = StatsPeriod.entries
    val selectedIndex = periods.indexOf(selected).coerceAtLeast(0)
    val pillInset = 4.dp
    val switchHeight = u * 102f
    val pillShape = RoundedCornerShape(12.dp)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(switchHeight)
            .wispGlass(STATS_CARD_SHAPE)
            .clip(STATS_CARD_SHAPE)
            .background(Color.Black.copy(alpha = 0.16f))
            .border(0.75.dp, Color.White.copy(alpha = 0.12f), STATS_CARD_SHAPE)
            .padding(pillInset),
    ) {
        val segmentWidth = maxWidth / periods.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
            label = "stats-period-pill",
        )
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(pillShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            lerp(accent, Color.White, 0.25f).copy(alpha = 0.34f),
                            accent.copy(alpha = 0.20f),
                        ),
                    ),
                )
                .border(0.75.dp, Color.White.copy(alpha = 0.22f), pillShape),
        )
        Row(Modifier.fillMaxSize()) {
            periods.forEach { p ->
                val isSelected = p == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(pillShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(p) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = p.label,
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.62f),
                        fontFamily = AuraFontFamily,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        fontSize = designSp(34f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroTranslucentGraphCard(
    snap: PeriodStatsSnapshot,
    accent: Color,
) {
    val u = designUnit()
    val ink = rememberListInk()
    val haptics = LocalHapticFeedback.current
    var scrubIndex by remember(snap.period) { mutableStateOf<Int?>(null) }

    val reveal = remember { Animatable(0f) }
    LaunchedEffect(snap.period, snap.totalMs) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(durationMillis = 520, easing = GRAPH_REVEAL_EASE))
    }

    val buckets = snap.buckets
    val activeBucket = scrubIndex?.let { buckets.getOrNull(it) }
    val headlineTime = ListeningStatsCalculator.formatListeningTime(activeBucket?.playedMs ?: snap.totalMs)
    val subLine = if (activeBucket != null) {
        "${activeBucket.listens} écoute${if (activeBucket.listens > 1) "s" else ""} · ${activeBucket.detailLabel}"
    } else {
        "${snap.listenCount} écoute${if (snap.listenCount > 1) "s" else ""} · ${snap.uniqueTracks} titre${if (snap.uniqueTracks > 1) "s" else ""}"
    }
    val brightAccent = remember(accent) { lerp(accent, Color.White, 0.34f) }

    TranslucentGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = u * 36f, vertical = u * 32f),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headlineTime,
                        color = Color.White,
                        style = TextStyle(
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = designSp(70f),
                            lineHeight = designSp(76f),
                            fontFeatureSettings = TABULAR_NUMBERS,
                        ),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(u * 4f))
                    Text(
                        text = subLine,
                        color = ink.secondary,
                        style = TextStyle(
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = designSp(30f),
                            lineHeight = designSp(38f),
                            fontFeatureSettings = TABULAR_NUMBERS,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (activeBucket != null) {
                    BadgePill(
                        text = activeBucket.detailLabel,
                        tint = brightAccent,
                    )
                } else if (snap.deltaPercent != null) {
                    val delta = snap.deltaPercent
                    val positive = delta >= 0
                    val label = if (positive) "+$delta % ↗" else "$delta % ↘"
                    val badgeColor = if (positive) Color(0xFF7BE8A8) else Color(0xFFFF9B8E)
                    BadgePill(text = label, tint = badgeColor)
                }
            }

            Spacer(Modifier.height(u * 26f))

            val maxMs = remember(buckets) { (buckets.maxOfOrNull { it.playedMs } ?: 0L).coerceAtLeast(60_000L) }
            val maxLabel = remember(maxMs) { ListeningStatsCalculator.formatListeningTime(maxMs) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(192.dp)
                    .pointerInput(buckets) {
                        if (buckets.isEmpty()) return@pointerInput
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var dx = 0f
                            var dy = 0f
                            var scrubbing = false
                            var lastIdx = -1

                            fun updateAt(xPx: Float) {
                                val w = size.width.coerceAtLeast(1).toFloat()
                                val frac = (xPx / w).coerceIn(0f, 1f)
                                val idx = (frac * (buckets.size - 1)).roundToInt().coerceIn(0, buckets.lastIndex)
                                if (idx != lastIdx) {
                                    lastIdx = idx
                                    scrubIndex = idx
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }

                            updateAt(down.position.x)
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val d = change.positionChange()
                                dx += d.x
                                dy += d.y
                                if (!scrubbing && (abs(dx) > slop || abs(dy) > slop)) {
                                    if (abs(dx) >= abs(dy)) {
                                        scrubbing = true
                                    } else {
                                        // User is scrolling the LazyColumn vertically: release scrub cleanly.
                                        break
                                    }
                                }
                                if (scrubbing) {
                                    change.consume()
                                    updateAt(change.position.x)
                                }
                            }
                            scrubIndex = null
                        }
                    },
            ) {
                if (buckets.isNotEmpty() && snap.totalMs > 0L) {
                    Text(
                        text = maxLabel,
                        color = Color.White.copy(alpha = 0.42f),
                        style = TextStyle(
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = designSp(24f),
                            fontFeatureSettings = TABULAR_NUMBERS,
                        ),
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (buckets.size < 2) return@Canvas
                    val topPad = 14.dp.toPx()
                    val bottomPad = 10.dp.toPx()
                    val sidePad = 6.dp.toPx()
                    val chartW = (size.width - sidePad * 2f).coerceAtLeast(1f)
                    val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                    val baselineY = topPad + chartH

                    // Translucent subtle horizontal gridlines
                    val gridColor = Color.White.copy(alpha = 0.07f)
                    for (g in 0..2) {
                        val gy = topPad + chartH * (g / 2f)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, gy),
                            end = Offset(size.width, gy),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }

                    val count = buckets.size
                    val stepX = chartW / (count - 1).coerceAtLeast(1)
                    val xs = FloatArray(count) { i -> sidePad + i * stepX }
                    val ys = FloatArray(count) { i ->
                        val ratio = if (snap.totalMs <= 0L) 0f else (buckets[i].playedMs.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
                        baselineY - ratio * chartH
                    }

                    val linePath = buildMonotoneSplinePath(xs, ys)
                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(xs.last(), baselineY)
                        lineTo(xs.first(), baselineY)
                        close()
                    }

                    val revealX = sidePad + chartW * reveal.value
                    clipRect(left = 0f, top = 0f, right = revealX + sidePad, bottom = size.height) {
                        // Translucent vertical gradient fill letting EctoMesh aurora shine through
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to accent.copy(alpha = 0.36f),
                                    0.55f to accent.copy(alpha = 0.13f),
                                    1.0f to Color.Transparent,
                                ),
                                startY = topPad,
                                endY = baselineY,
                            ),
                        )

                        // Soft outer translucent glow stroke
                        drawPath(
                            path = linePath,
                            color = accent.copy(alpha = 0.24f),
                            style = Stroke(
                                width = 7.5.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )

                        // Crisp luminous foreground curve
                        drawPath(
                            path = linePath,
                            color = brightAccent,
                            style = Stroke(
                                width = 2.8.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )

                        // Subtle dots on sparser views (7J and monthly Tout)
                        if (count <= 12) {
                            val dotR = 3.2.dp.toPx()
                            for (i in 0 until count) {
                                if (buckets[i].playedMs <= 0L && scrubIndex != i) continue
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.90f),
                                    radius = dotR,
                                    center = Offset(xs[i], ys[i]),
                                )
                            }
                        }
                    }

                    // Active finger scrub guide + luminous halo point
                    val activeIdx = scrubIndex
                    if (activeIdx != null && activeIdx in 0 until count) {
                        val ax = xs[activeIdx]
                        val ay = ys[activeIdx]
                        drawLine(
                            brush = Brush.verticalGradient(
                                listOf(
                                    brightAccent.copy(alpha = 0.85f),
                                    accent.copy(alpha = 0.18f),
                                ),
                                startY = topPad,
                                endY = baselineY,
                            ),
                            start = Offset(ax, topPad),
                            end = Offset(ax, baselineY),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                        drawCircle(
                            color = accent.copy(alpha = 0.30f),
                            radius = 12.dp.toPx(),
                            center = Offset(ax, ay),
                        )
                        drawCircle(
                            color = brightAccent,
                            radius = 6.dp.toPx(),
                            center = Offset(ax, ay),
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 3.2.dp.toPx(),
                            center = Offset(ax, ay),
                        )
                    }
                }
            }

            Spacer(Modifier.height(u * 10f))
            GraphXAxisLabels(
                buckets = buckets,
                period = snap.period,
                scrubIndex = scrubIndex,
                accent = brightAccent,
            )
        }
    }
}

/**
 * Monotone Fritsch-Carlson cubic Hermite spline so flat zero segments never dip below the baseline
 * and daily peaks stay smooth without artificial ringing.
 */
private fun buildMonotoneSplinePath(xs: FloatArray, ys: FloatArray): Path {
    val n = xs.size
    val path = Path()
    if (n == 0) return path
    path.moveTo(xs[0], ys[0])
    if (n == 1) return path
    if (n == 2) {
        path.lineTo(xs[1], ys[1])
        return path
    }
    val d = FloatArray(n - 1)
    val m = FloatArray(n)
    for (i in 0 until n - 1) {
        val dx = (xs[i + 1] - xs[i]).coerceAtLeast(1e-4f)
        d[i] = (ys[i + 1] - ys[i]) / dx
    }
    m[0] = d[0]
    m[n - 1] = d[n - 2]
    for (i in 1 until n - 1) {
        m[i] = if (d[i - 1] * d[i] <= 0f) 0f else (d[i - 1] + d[i]) * 0.5f
    }
    for (i in 0 until n - 1) {
        if (abs(d[i]) < 1e-6f) {
            m[i] = 0f
            m[i + 1] = 0f
        } else {
            val a = m[i] / d[i]
            val b = m[i + 1] / d[i]
            val h = kotlin.math.hypot(a.toDouble(), b.toDouble()).toFloat()
            if (h > 3f) {
                val t = 3f / h
                m[i] = t * a * d[i]
                m[i + 1] = t * b * d[i]
            }
        }
    }
    for (i in 0 until n - 1) {
        val dx = xs[i + 1] - xs[i]
        val c1x = xs[i] + dx / 3f
        val c1y = ys[i] + m[i] * dx / 3f
        val c2x = xs[i + 1] - dx / 3f
        val c2y = ys[i + 1] - m[i + 1] * dx / 3f
        path.cubicTo(c1x, c1y, c2x, c2y, xs[i + 1], ys[i + 1])
    }
    return path
}

@Composable
private fun GraphXAxisLabels(
    buckets: List<StatsBucket>,
    period: StatsPeriod,
    scrubIndex: Int?,
    accent: Color,
) {
    if (buckets.isEmpty()) return
    val indices = remember(buckets.size, period) {
        when {
            buckets.size <= 8 -> buckets.indices.toList()
            period == StatsPeriod.ALL -> {
                val step = ((buckets.size - 1) / 5f).coerceAtLeast(1f)
                (0..5).map { (it * step).roundToInt().coerceIn(0, buckets.lastIndex) }.distinct()
            }
            else -> {
                val step = (buckets.size - 1) / 4f
                (0..4).map { (it * step).roundToInt().coerceIn(0, buckets.lastIndex) }.distinct()
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        indices.forEach { idx ->
            val highlighted = scrubIndex == idx || (scrubIndex == null && idx == buckets.lastIndex)
            Text(
                text = buckets[idx].shortLabel,
                color = if (highlighted) accent else Color.White.copy(alpha = 0.48f),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = if (highlighted) FontWeight.ExtraBold else FontWeight.SemiBold,
                    fontSize = designSp(26f),
                    fontFeatureSettings = TABULAR_NUMBERS,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BadgePill(text: String, tint: Color) {
    val u = designUnit()
    val shape = RoundedCornerShape(100)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(tint.copy(alpha = 0.16f))
            .border(0.75.dp, tint.copy(alpha = 0.34f), shape)
            .padding(horizontal = u * 22f, vertical = u * 10f),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = tint,
            style = TextStyle(
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = designSp(28f),
                fontFeatureSettings = TABULAR_NUMBERS,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun KpiGlassTile(
    value: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val ink = rememberListInk()
    TranslucentGlassCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = u * 22f, vertical = u * 22f),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = value,
                color = lerp(accent, Color.White, 0.55f),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = designSp(42f),
                    lineHeight = designSp(48f),
                    fontFeatureSettings = TABULAR_NUMBERS,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(u * 4f))
            Text(
                text = label,
                color = ink.secondary,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = designSp(26f),
                lineHeight = designSp(32f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StatsSectionTitle(
    text: String,
    rise: Int,
    pageKey: String?,
) {
    val u = designUnit()
    val ink = rememberListInk()
    Text(
        text = text,
        color = ink.title,
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = designSp(44f),
        lineHeight = designSp(52f),
        modifier = Modifier
            .fillMaxWidth()
            .heroRipple(pageKey = pageKey)
            .heroRise(rise)
            .padding(start = u * 40f, end = u * 40f, top = u * 42f, bottom = u * 20f),
    )
}

@Composable
private fun TopArtistBubble(
    artist: RankedArtistStat,
    rank: Int,
    accent: Color,
    pageKey: String?,
    onClick: () -> Unit,
) {
    val u = designUnit()
    val ink = rememberListInk()
    val avatarSize = u * 184f
    val photo = rememberArtistImage(artist.name)
    val anchor = remember(artist.name) { HeroAnchor() }
    val heroKey = "artist:${artist.localArtistId ?: artist.name}"

    Column(
        modifier = Modifier
            .width(avatarSize + u * 20f)
            .heroRipple(pageKey = pageKey)
            .heroAnchor(heroKey, anchor)
            .pressScale(0.955f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(avatarSize)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(Color(0xFF1F1F27))
                    .border(
                        width = if (rank == 1) 1.5.dp else 0.75.dp,
                        color = if (rank == 1) lerp(accent, Color.White, 0.30f).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = artist.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
                    color = Color(0xFFC4C4CD),
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = designSp(58f),
                )
                if (photo != null) {
                    AlbumArt(
                        uri = photo,
                        contentDescription = artist.name,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxSize(),
                        targetSizeDp = avatarSize,
                        cacheKey = photo.toString(),
                    )
                }
            }
            // Subtle rank badge on top-left
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(u * 52f)
                    .clip(CircleShape)
                    .background(if (rank == 1) accent else Color(0xCC12121A))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = rank.toString(),
                    color = Color.White,
                    style = TextStyle(
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = designSp(26f),
                        fontFeatureSettings = TABULAR_NUMBERS,
                    ),
                )
            }
        }
        Spacer(Modifier.height(u * 14f))
        Text(
            text = artist.name,
            color = ink.title,
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = designSp(32f),
            lineHeight = designSp(38f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = ListeningStatsCalculator.formatListeningTime(artist.playedMs),
            color = ink.secondary,
            style = TextStyle(
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = designSp(26f),
                lineHeight = designSp(32f),
                fontFeatureSettings = TABULAR_NUMBERS,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun RhythmAndGenresCard(
    timeOfDay: List<TimeSlotStat>,
    topGenres: List<GenreStat>,
    accent: Color,
) {
    val u = designUnit()
    val ink = rememberListInk()
    val brightAccent = remember(accent) { lerp(accent, Color.White, 0.30f) }

    TranslucentGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = u * 34f, vertical = u * 30f),
            verticalArrangement = Arrangement.spacedBy(u * 20f),
        ) {
            if (timeOfDay.isNotEmpty()) {
                val peakFraction = timeOfDay.maxOfOrNull { it.fraction } ?: 0f
                Text(
                    text = "Moments d'écoute",
                    color = ink.secondary,
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(28f),
                )
                Column(verticalArrangement = Arrangement.spacedBy(u * 14f)) {
                    timeOfDay.forEach { slot ->
                        val isPeak = slot.fraction >= peakFraction && peakFraction > 0f
                        ProportionBarRow(
                            label = slot.label,
                            percent = slot.percent,
                            fraction = slot.fraction,
                            barColor = if (isPeak) brightAccent else Color.White.copy(alpha = 0.45f),
                            highlight = isPeak,
                        )
                    }
                }
            }

            if (timeOfDay.isNotEmpty() && topGenres.isNotEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.09f)),
                )
            }

            if (topGenres.isNotEmpty()) {
                Text(
                    text = "Styles dominants",
                    color = ink.secondary,
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(28f),
                )
                Column(verticalArrangement = Arrangement.spacedBy(u * 14f)) {
                    topGenres.forEachIndexed { idx, genre ->
                        ProportionBarRow(
                            label = genre.name,
                            percent = genre.percent,
                            fraction = genre.fraction,
                            barColor = if (idx == 0) brightAccent else accent.copy(alpha = (0.72f - idx * 0.14f).coerceAtLeast(0.28f)),
                            highlight = idx == 0,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProportionBarRow(
    label: String,
    percent: Int,
    fraction: Float,
    barColor: Color,
    highlight: Boolean,
) {
    val u = designUnit()
    Column(verticalArrangement = Arrangement.spacedBy(u * 8f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = if (highlight) Color.White else Color.White.copy(alpha = 0.78f),
                fontFamily = AuraFontFamily,
                fontWeight = if (highlight) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = designSp(32f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$percent %",
                color = if (highlight) barColor else Color.White.copy(alpha = 0.58f),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(30f),
                    fontFeatureSettings = TABULAR_NUMBERS,
                ),
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
        ) {
            val r = CornerRadius(size.height * 0.5f, size.height * 0.5f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.08f),
                size = size,
                cornerRadius = r,
            )
            val fillW = (size.width * fraction.coerceIn(0f, 1f)).coerceAtLeast(if (fraction > 0f) size.height else 0f)
            if (fillW > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            barColor.copy(alpha = 0.55f),
                            barColor,
                        ),
                        endX = fillW,
                    ),
                    size = Size(fillW, size.height),
                    cornerRadius = r,
                )
            }
        }
    }
}

private fun statsAlbumTarget(album: Album, tracksOf: (Long) -> List<com.ikko.aura.data.model.Track>): LibraryContextTarget =
    if (album.remoteId != null) {
        LibraryContextTarget.RemoteAlbumTarget(album.remoteId, album.title, album.artist, album.artworkUri?.toString())
    } else {
        LibraryContextTarget.AlbumTarget(album, tracksOf(album.id))
    }
