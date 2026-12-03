package com.ikko.aura.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.rememberArtistImage
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.GlassSegmentedSwitch
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.HeroPhase
import com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA
import com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.LocalAuraBackdrop
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.LocalMeshBackdrop
import com.ikko.aura.ui.components.LocalWispBackdrop
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.PageHeader
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.rememberPlayerAccent
import com.ikko.aura.ui.screens.artist.ArtistAlbumCard
import com.ikko.aura.ui.screens.library.LibraryListRow
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.DecadeStat
import com.ikko.aura.viewmodel.ListeningStatsCalculator
import com.ikko.aura.viewmodel.ListeningStatsViewModel
import com.ikko.aura.viewmodel.PeriodStatsSnapshot
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.RankedArtistStat
import com.ikko.aura.viewmodel.StatsBucket
import com.ikko.aura.viewmodel.StatsPeriod
import com.ikko.aura.viewmodel.rememberAlbumTracks
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TOP_TRACKS_SHOWN = 5
private val PERIOD_LABELS = listOf("7J", "30J", "Tout")
private val CHART_MODE_LABELS = listOf("Activité", "24h")
private val TOPS_TAB_LABELS = listOf("Artistes", "Albums", "Titres")

/**
 * Statistiques screen built strictly from Aura Ink's own components:
 * [SettingsHeader], [GlassSegmentedSwitch], bare typography over EctoMesh, sculpted translucent
 * animated bar charts, native [ArtistAlbumCard] / [LibraryListRow], and [SettingsGroup] editorial rows.
 */
@Composable
internal fun StatsPage(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    statsViewModel: ListeningStatsViewModel = hiltViewModel(),
) {
    val ui by statsViewModel.uiState.collectAsStateWithLifecycle()
    var periodIndex by rememberSaveable { mutableIntStateOf(0) }
    var chartMode by rememberSaveable { mutableIntStateOf(0) } // 0 = Activité, 1 = Horloge 24h
    var topsTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Artistes, 1 = Albums, 2 = Titres

    val period = StatsPeriod.entries[periodIndex.coerceIn(0, StatsPeriod.entries.lastIndex)]
    val snap = ui.forPeriod(period)

    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val hero = LocalHero.current
    val accent = rememberPlayerAccent()
    val ink = rememberListInk()
    val tracksOf = rememberAlbumTracks()
    val glassBackdrop = LocalMeshBackdrop.current ?: LocalWispBackdrop.current ?: LocalAuraBackdrop.current

    val nowPlayingState = remember(playerViewModel) {
        playerViewModel.uiState.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = playerViewModel.uiState.value.let { it.currentTrack?.id to it.isPlaying },
    )
    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }

    val headerSubtitle = when {
        !ui.loaded -> "Chargement…"
        snap.listenCount == 0 -> "Aucune écoute sur cette période"
        else -> "${snap.listenCount} écoute${if (snap.listenCount > 1) "s" else ""} · ${snap.uniqueArtists} artiste${if (snap.uniqueArtists > 1) "s" else ""}"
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
                        subtitle = headerSubtitle,
                        onBack = {},
                    )
                }

                // Native iOS-26 liquid glass period switch (same control as Search's ScopeSwitch).
                item(key = "stats_period", contentType = "switch") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = u * 40f)
                            .padding(top = u * 16f, bottom = u * 32f)
                            .heroRise(1),
                    ) {
                        GlassSegmentedSwitch(
                            labels = PERIOD_LABELS,
                            selected = periodIndex,
                            onSelect = { periodIndex = it },
                            height = u * PageHeader.BAR_HEIGHT,
                            backdrop = glassBackdrop,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // Hero translucent animated bar chart sitting directly on the EctoMesh canvas.
                item(key = "stats_hero_bars", contentType = "hero_bars") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = u * 40f)
                            .heroRise(2),
                    ) {
                        HeroTranslucentBarSection(
                            snap = snap,
                            chartMode = chartMode,
                            onChartMode = { chartMode = it },
                            accent = accent,
                            glassBackdrop = glassBackdrop,
                        )
                    }
                }

                if (ui.loaded && snap.listenCount == 0) {
                    item(key = "stats_empty", contentType = "empty") {
                        Text(
                            text = "Écoute quelques morceaux pour voir apparaître tes tops, tes découvertes et ton rythme.",
                            color = ink.secondary,
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = designSp(32f),
                            lineHeight = designSp(44f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = u * 40f, vertical = u * 36f)
                                .heroRise(3),
                        )
                    }
                }

                // Tops section (Artistes / Albums / Titres) switched by native GlassSegmentedSwitch.
                val hasAnyTop = snap.topArtists.isNotEmpty() || snap.topAlbums.isNotEmpty() || snap.topTracks.isNotEmpty()
                if (hasAnyTop) {
                    item(key = "stats_tops_header", contentType = "section_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = u * 40f)
                                .padding(top = u * 48f, bottom = u * 24f)
                                .heroRise(3),
                            verticalArrangement = Arrangement.spacedBy(u * 20f),
                        ) {
                            Text(
                                text = "Les plus écoutés",
                                color = ink.title,
                                fontFamily = AuraFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = designSp(44f),
                                lineHeight = designSp(52f),
                            )
                            GlassSegmentedSwitch(
                                labels = TOPS_TAB_LABELS,
                                selected = topsTab,
                                onSelect = { topsTab = it },
                                height = u * 96f,
                                backdrop = glassBackdrop,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    item(key = "stats_tops_body", contentType = "tops_body") {
                        AnimatedContent(
                            targetState = topsTab,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                            label = "stats-tops-tab",
                        ) { tab ->
                            when (tab) {
                                0 -> TopArtistsRow(
                                    artists = snap.topArtists,
                                    pageKey = pageKey,
                                    hero = hero,
                                    navController = navController,
                                )
                                1 -> TopAlbumsRow(
                                    albums = snap.topAlbums,
                                    pageKey = pageKey,
                                    navController = navController,
                                    tracksOf = tracksOf,
                                    onLongClick = { menu.show(it) },
                                )
                                else -> TopTracksColumn(
                                    tracks = snap.topTracks.take(TOP_TRACKS_SHOWN),
                                    allTopTracks = snap.topTracks.map { it.track },
                                    nowPlayingProvider = nowPlayingProvider,
                                    accent = accent,
                                    pageKey = pageKey,
                                    hero = hero,
                                    playerViewModel = playerViewModel,
                                    onLongClick = { menu.show(it) },
                                )
                            }
                        }
                    }
                }

                // Editorial highlights in Aura Ink's native SettingsGroup (Discovery, Obsession, Record Day, Streak, Completion).
                val hasHighlights = snap.obsession != null ||
                    snap.discovery != null ||
                    snap.recordDay != null ||
                    snap.streakDays > 0 ||
                    snap.longestStreakDays > 0 ||
                    snap.completionPercent != null

                if (hasHighlights) {
                    item(key = "stats_highlights", contentType = "highlights") {
                        Spacer(Modifier.height(u * 12f))
                        SettingsGroup(title = "Habitudes") {
                            var first = true
                            @Composable fun sep() {
                                if (!first) SettingsDivider()
                                first = false
                            }

                            snap.obsession?.let { obs ->
                                sep()
                                ObsessionRow(
                                    track = obs.track,
                                    detail = if (obs.replays > 0) {
                                        "En boucle · ${obs.listens} écoutes (${obs.replays} relance${if (obs.replays > 1) "s" else ""})"
                                    } else {
                                        "En boucle · ${obs.listens} écoutes"
                                    },
                                    onClick = { playerViewModel.playQueue(listOf(obs.track), 0) },
                                    onLongClick = { menu.show(obs.track) },
                                )
                            }

                            snap.discovery?.let { disc ->
                                sep()
                                StatEditorialRow(
                                    label = "Découvertes",
                                    value = "${disc.discoveryPercent} %",
                                    detail = buildString {
                                        append("${disc.newTracks} nouveau${if (disc.newTracks > 1) "x" else ""} titre${if (disc.newTracks > 1) "s" else ""}")
                                        if (disc.newArtists > 0) {
                                            append(" · ${disc.newArtists} nouvel${if (disc.newArtists > 1) "s" else ""} artiste${if (disc.newArtists > 1) "s" else ""}")
                                        }
                                    },
                                )
                            }

                            snap.recordDay?.let { rec ->
                                sep()
                                StatEditorialRow(
                                    label = "Jour record",
                                    value = ListeningStatsCalculator.formatListeningTime(rec.playedMs),
                                    detail = "${rec.detailLabel} · ${rec.listens} écoute${if (rec.listens > 1) "s" else ""}",
                                )
                            }

                            if (snap.streakDays > 0 || snap.longestStreakDays > 0) {
                                sep()
                                val streakValue = if (snap.streakDays > 0) "${snap.streakDays} j" else "0 j"
                                val streakDetail = if (snap.longestStreakDays > snap.streakDays) {
                                    "Record personnel : ${snap.longestStreakDays} jours d'affilée"
                                } else if (snap.streakDays > 0) {
                                    "Meilleure série en cours"
                                } else null
                                StatEditorialRow(
                                    label = "Série d'écoute",
                                    value = streakValue,
                                    detail = streakDetail,
                                )
                            }

                            snap.completionPercent?.let { pct ->
                                sep()
                                StatEditorialRow(
                                    label = "Écoutés en entier",
                                    value = "$pct %",
                                    detail = if (snap.peakHourLabel.isNotEmpty()) "Pic d'écoute autour de ${snap.peakHourLabel}" else null,
                                )
                            }
                        }
                    }
                }

                // ListenBrainz Era + Wrapped average release year: compact translucent decade bar chart.
                if (snap.decades.size >= 2) {
                    item(key = "stats_decades", contentType = "decades") {
                        DecadesTranslucentBarSection(
                            decades = snap.decades,
                            averageYear = snap.averageYear,
                            accent = accent,
                        )
                    }
                }

                // ListenBrainz Artist Origins + Genres + Wrapped Sound Profile in native SettingsGroup.
                val hasOriginOrSound = snap.topCountries.isNotEmpty() || snap.topGenres.isNotEmpty() || snap.soundProfile != null
                if (hasOriginOrSound) {
                    item(key = "stats_profile_group", contentType = "profile_group") {
                        Spacer(Modifier.height(u * 12f))
                        SettingsGroup(title = "Origines & Son") {
                            var first = true
                            @Composable fun sep() {
                                if (!first) SettingsDivider()
                                first = false
                            }

                            if (snap.topCountries.isNotEmpty()) {
                                sep()
                                val primary = snap.topCountries.first()
                                val others = snap.topCountries.drop(1).joinToString(" · ") { "${it.name} ${it.percent} %" }
                                StatEditorialRow(
                                    label = "Pays d'origine",
                                    value = "${primary.name} · ${primary.percent} %",
                                    detail = others.ifEmpty { null },
                                )
                            }

                            if (snap.topGenres.isNotEmpty()) {
                                sep()
                                val primary = snap.topGenres.first()
                                val others = snap.topGenres.drop(1).joinToString(" · ") { "${it.name} ${it.percent} %" }
                                StatEditorialRow(
                                    label = "Styles",
                                    value = "${primary.name} · ${primary.percent} %",
                                    detail = others.ifEmpty { null },
                                )
                            }

                            snap.soundProfile?.let { sp ->
                                sep()
                                val mainVal = sp.avgBpm?.let { "$it BPM" } ?: sp.moodLabel.orEmpty()
                                val subVal = buildList {
                                    if (sp.avgBpm != null && sp.moodLabel != null) add(sp.moodLabel)
                                    sp.energyPercent?.let { add("Énergie $it %") }
                                }.joinToString(" · ").ifEmpty { null }
                                StatEditorialRow(
                                    label = "Profil sonore",
                                    value = mainVal,
                                    detail = subVal,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Bare editorial headline + compact mode switch (Activité / 24h) + large translucent animated bar chart.
 * Each bar rises with a staggered spring and responds to finger scrubbing with haptic ticks.
 */
@Composable
private fun HeroTranslucentBarSection(
    snap: PeriodStatsSnapshot,
    chartMode: Int,
    onChartMode: (Int) -> Unit,
    accent: Color,
    glassBackdrop: com.ikko.aura.ui.components.backdrop.Backdrop,
) {
    val u = designUnit()
    val ink = rememberListInk()
    val buckets = if (chartMode == 0) snap.buckets else snap.hourlyBuckets
    var scrubIndex by remember(snap.period, chartMode) { mutableStateOf<Int?>(null) }

    val activeBucket = scrubIndex?.let { buckets.getOrNull(it) }
    val headline = ListeningStatsCalculator.formatListeningTime(activeBucket?.playedMs ?: snap.totalMs)
    val subtitle = if (activeBucket != null) {
        "${activeBucket.detailLabel} · ${activeBucket.listens} écoute${if (activeBucket.listens > 1) "s" else ""}"
    } else if (chartMode == 1 && snap.peakHourLabel.isNotEmpty()) {
        "Pic autour de ${snap.peakHourLabel} · glisse sur les barres"
    } else {
        "${snap.listenCount} écoute${if (snap.listenCount > 1) "s" else ""} · ${snap.uniqueTracks} titre${if (snap.uniqueTracks > 1) "s" else ""}"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headline,
                    color = ink.title,
                    style = TextStyle(
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = designSp(76f),
                        lineHeight = designSp(82f),
                        fontFeatureSettings = TABULAR_NUMBERS,
                    ),
                    maxLines = 1,
                )
                Spacer(Modifier.height(u * 4f))
                Text(
                    text = subtitle,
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
            Spacer(Modifier.width(u * 20f))
            GlassSegmentedSwitch(
                labels = CHART_MODE_LABELS,
                selected = chartMode,
                onSelect = onChartMode,
                height = u * 84f,
                equalWidths = false,
                backdrop = glassBackdrop,
            )
        }

        Spacer(Modifier.height(u * 28f))

        TranslucentAnimatedBarChart(
            buckets = buckets,
            period = snap.period,
            isHourly = chartMode == 1,
            accent = accent,
            scrubIndex = scrubIndex,
            onScrub = { scrubIndex = it },
            height = 204.dp,
            animationKey = "${snap.period.name}:$chartMode:${snap.totalMs}",
        )
    }
}

/**
 * Translucent glass-like vertical bar chart with staggered elastic spring entry and direct finger scrubbing.
 * Drawn directly over the live EctoMesh so every translucent capsule lets the aurora breathe through it.
 */
@Composable
private fun TranslucentAnimatedBarChart(
    buckets: List<StatsBucket>,
    period: StatsPeriod,
    isHourly: Boolean,
    accent: Color,
    scrubIndex: Int?,
    onScrub: (Int?) -> Unit,
    height: Dp,
    animationKey: String,
) {
    val haptics = LocalHapticFeedback.current
    val count = buckets.size
    val maxMs = remember(buckets) { (buckets.maxOfOrNull { it.playedMs } ?: 0L).coerceAtLeast(60_000L) }
    val hasAny = remember(buckets) { buckets.any { it.playedMs > 0L } }
    val peakIdx = remember(buckets) {
        if (!hasAny) -1 else buckets.indices.maxByOrNull { buckets[it].playedMs } ?: -1
    }

    // Per-bar Animatable so bars rise in a staggered organic spring wave on open and period switches.
    val barProgress = remember(count) { List(count) { Animatable(0f) } }
    LaunchedEffect(animationKey, count) {
        barProgress.forEach { it.snapTo(0f) }
        val staggerMs = when {
            count <= 8 -> 34L
            count <= 14 -> 22L
            else -> 10L
        }
        barProgress.forEachIndexed { i, anim ->
            launch {
                if (i > 0) delay(i * staggerMs)
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.70f,
                        stiffness = 300f,
                        visibilityThreshold = 0.002f,
                    ),
                )
            }
        }
    }

    val brightAccent = remember(accent) { lerp(accent, Color.White, 0.34f) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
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
                            val idx = ((xPx / w) * buckets.size).toInt().coerceIn(0, buckets.lastIndex)
                            if (idx != lastIdx) {
                                lastIdx = idx
                                onScrub(idx)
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
                                    break
                                }
                            }
                            if (scrubbing) {
                                change.consume()
                                updateAt(change.position.x)
                            }
                        }
                        onScrub(null)
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (count == 0) return@Canvas
                val topPad = 6.dp.toPx()
                val bottomPad = 4.dp.toPx()
                val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                val baselineY = topPad + chartH

                // Delicate hairline baseline only (keeps the chart airy and uncluttered).
                drawLine(
                    color = Color.White.copy(alpha = 0.12f),
                    start = Offset(0f, baselineY),
                    end = Offset(size.width, baselineY),
                    strokeWidth = 1.dp.toPx(),
                )

                val gapFraction = when {
                    count <= 8 -> 0.30f
                    count <= 14 -> 0.28f
                    else -> 0.24f
                }
                val slotW = size.width / count
                val gap = (slotW * gapFraction).coerceIn(2.dp.toPx(), 14.dp.toPx())
                val barW = (slotW - gap).coerceAtLeast(3.dp.toPx())
                val radiusPx = (barW * 0.42f).coerceAtMost(14.dp.toPx())
                val minStubH = 5.dp.toPx()
                val rimStroke = Stroke(width = 0.85.dp.toPx())

                for (i in 0 until count) {
                    val left = i * slotW + (slotW - barW) * 0.5f
                    val targetFrac = if (!hasAny) 0f else (buckets[i].playedMs.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
                    val anim = barProgress.getOrNull(i)?.value ?: 1f
                    val isSelected = scrubIndex == i
                    val isPeak = scrubIndex == null && i == peakIdx && hasAny
                    val dimmed = scrubIndex != null && !isSelected

                    // Subtle empty-day glass track behind each bar so the rhythm stays legible.
                    if (count <= 14) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = if (dimmed) 0.025f else 0.045f),
                            topLeft = Offset(left, topPad),
                            size = Size(barW, chartH),
                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                        )
                    }

                    val rawH = if (targetFrac <= 0f) minStubH else (minStubH + (chartH - minStubH) * targetFrac)
                    val barH = (rawH * anim).coerceIn(if (targetFrac <= 0f) minStubH * anim else minStubH, chartH)
                    val topY = baselineY - barH
                    val alphaMult = if (dimmed) 0.34f else 1f

                    val topColor = when {
                        isSelected -> brightAccent.copy(alpha = 0.78f * alphaMult)
                        isPeak -> brightAccent.copy(alpha = 0.62f * alphaMult)
                        targetFrac <= 0f -> Color.White.copy(alpha = 0.10f * alphaMult)
                        else -> lerp(Color.White, accent, 0.38f).copy(alpha = 0.38f * alphaMult)
                    }
                    val bottomColor = when {
                        isSelected -> accent.copy(alpha = 0.34f * alphaMult)
                        isPeak -> accent.copy(alpha = 0.24f * alphaMult)
                        targetFrac <= 0f -> Color.White.copy(alpha = 0.04f * alphaMult)
                        else -> Color.White.copy(alpha = 0.09f * alphaMult)
                    }

                    // Translucent vertical glass fill
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(topColor, bottomColor),
                            startY = topY,
                            endY = baselineY,
                        ),
                        topLeft = Offset(left, topY),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                    )

                    // Crisp specular glass rim (matching Aura Ink's frosted edge light)
                    if (targetFrac > 0f || isSelected) {
                        val rimTop = if (isSelected || isPeak) Color.White.copy(alpha = 0.52f * alphaMult) else Color.White.copy(alpha = 0.24f * alphaMult)
                        val rimBottom = Color.White.copy(alpha = 0.04f * alphaMult)
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(rimTop, rimBottom),
                                startY = topY,
                                endY = baselineY,
                            ),
                            topLeft = Offset(left, topY),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                            style = rimStroke,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        BarChartAxisLabels(
            buckets = buckets,
            period = period,
            isHourly = isHourly,
            scrubIndex = scrubIndex,
            peakIdx = peakIdx,
            accent = brightAccent,
        )
    }
}

@Composable
private fun BarChartAxisLabels(
    buckets: List<StatsBucket>,
    period: StatsPeriod,
    isHourly: Boolean,
    scrubIndex: Int?,
    peakIdx: Int,
    accent: Color,
) {
    if (buckets.isEmpty()) return
    val indices = remember(buckets.size, period, isHourly) {
        when {
            isHourly -> listOf(0, 6, 12, 18, 23).filter { it in buckets.indices }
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
            val highlighted = scrubIndex == idx || (scrubIndex == null && idx == peakIdx)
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

/** Compact translucent bar chart for ListenBrainz Eras / Decades + Wrapped average year. */
@Composable
private fun DecadesTranslucentBarSection(
    decades: List<DecadeStat>,
    averageYear: Int?,
    accent: Color,
) {
    val u = designUnit()
    val ink = rememberListInk()
    var scrubIndex by remember(decades) { mutableStateOf<Int?>(null) }
    val buckets = remember(decades) {
        decades.map { d ->
            StatsBucket(
                shortLabel = d.label,
                detailLabel = "Années ${d.label} · ${d.percent} %",
                playedMs = d.playedMs,
                listens = d.percent,
            )
        }
    }
    val active = scrubIndex?.let { decades.getOrNull(it) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = u * 40f)
            .padding(top = u * 46f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Époques",
                color = ink.title,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = designSp(44f),
                lineHeight = designSp(52f),
            )
            val rightText = when {
                active != null -> "${active.label} · ${active.percent} %"
                averageYear != null -> "Moyenne · $averageYear"
                else -> ""
            }
            if (rightText.isNotEmpty()) {
                Text(
                    text = rightText,
                    color = ink.secondary,
                    style = TextStyle(
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = designSp(30f),
                        fontFeatureSettings = TABULAR_NUMBERS,
                    ),
                )
            }
        }
        Spacer(Modifier.height(u * 22f))
        TranslucentAnimatedBarChart(
            buckets = buckets,
            period = StatsPeriod.ALL,
            isHourly = false,
            accent = accent,
            scrubIndex = scrubIndex,
            onScrub = { scrubIndex = it },
            height = 128.dp,
            animationKey = "decades:${decades.hashCode()}",
        )
    }
}

@Composable
private fun TopArtistsRow(
    artists: List<RankedArtistStat>,
    pageKey: String?,
    hero: com.ikko.aura.ui.components.HeroState,
    navController: NavHostController,
) {
    val u = designUnit()
    val ink = rememberListInk()
    val avatarSize = u * 184f
    if (artists.isEmpty()) {
        EmptyTopNote("Aucun artiste sur cette période")
        return
    }
    LazyRow(
        contentPadding = PaddingValues(horizontal = u * 40f),
        horizontalArrangement = Arrangement.spacedBy(u * 28f),
    ) {
        itemsIndexed(artists, key = { _, a -> "artist:${a.name}" }, contentType = { _, _ -> "artist_card" }) { _, artist ->
            val photo = rememberArtistImage(artist.name)
            val anchor = remember(artist.name) { HeroAnchor() }
            val heroKey = "artist:${artist.localArtistId ?: artist.name}"
            Column(
                modifier = Modifier
                    .width(avatarSize + u * 16f)
                    .heroRipple(pageKey = pageKey)
                    .heroAnchor(heroKey, anchor)
                    .pressScale(0.955f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (hero.phase == HeroPhase.Closing) return@clickable
                        val route = if (artist.localArtistId != null) {
                            AuraDestination.ArtistPattern.route(artist.localArtistId.toString())
                        } else {
                            AuraDestination.YtmArtistPattern.route(artist.name)
                        }
                        navController.navigate(route)
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(avatarSize)
                        .clip(CircleShape)
                        .background(Color(0xFF1F1F27)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = artist.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
                        color = Color(0xFFC4C4CD),
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = designSp(56f),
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
    }
}

@Composable
private fun TopAlbumsRow(
    albums: List<com.ikko.aura.viewmodel.RankedAlbumStat>,
    pageKey: String?,
    navController: NavHostController,
    tracksOf: (Long) -> List<Track>,
    onLongClick: (LibraryContextTarget) -> Unit,
) {
    val u = designUnit()
    if (albums.isEmpty()) {
        EmptyTopNote("Aucun album sur cette période")
        return
    }
    LazyRow(
        contentPadding = PaddingValues(horizontal = u * 40f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(albums, key = { _, a -> "album:${a.album.id}" }, contentType = { _, _ -> "album_card" }) { index, item ->
            ArtistAlbumCard(
                album = item.album,
                index = index + 1,
                artistHeroKey = pageKey ?: "stats:",
                navController = navController,
                subtitle = ListeningStatsCalculator.formatListeningTime(item.playedMs),
                onLongClick = { onLongClick(statsAlbumTarget(item.album, tracksOf)) },
            )
        }
    }
}

@Composable
private fun TopTracksColumn(
    tracks: List<com.ikko.aura.viewmodel.RankedTrackStat>,
    allTopTracks: List<Track>,
    nowPlayingProvider: () -> Pair<String?, Boolean>,
    accent: Color,
    pageKey: String?,
    hero: com.ikko.aura.ui.components.HeroState,
    playerViewModel: PlayerViewModel,
    onLongClick: (Track) -> Unit,
) {
    val u = designUnit()
    if (tracks.isEmpty()) {
        EmptyTopNote("Aucun titre sur cette période")
        return
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = u * 40f)) {
        tracks.forEachIndexed { index, item ->
            val track = item.track
            val isPlayingTrack by remember(track.id) { derivedStateOf { nowPlayingProvider().first == track.id } }
            val isPlayingAudio by remember(track.id) {
                derivedStateOf { nowPlayingProvider().let { it.first == track.id && it.second } }
            }
            val trailing = remember(item.listenCount, item.playedMs) {
                "${item.listenCount}× · ${ListeningStatsCalculator.formatListeningTime(item.playedMs)}"
            }
            Box(Modifier.heroRipple(pageKey = pageKey)) {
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
                            playerViewModel.playQueue(allTopTracks, index)
                        }
                    },
                    onLongClick = {
                        if (hero.phase != HeroPhase.Closing) onLongClick(track)
                    },
                )
            }
        }
    }
}

@Composable
private fun EmptyTopNote(text: String) {
    val u = designUnit()
    val ink = rememberListInk()
    Text(
        text = text,
        color = ink.secondary,
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = designSp(32f),
        modifier = Modifier.padding(horizontal = u * 40f, vertical = u * 16f),
    )
}

/** Native SettingsGroup editorial row: label on left, tabular value on right, optional quiet detail below. */
@Composable
private fun StatEditorialRow(
    label: String,
    value: String,
    detail: String? = null,
) {
    val u = designUnit()
    val ink = rememberListInk()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = u * 28f, vertical = u * 24f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                color = ink.title,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = designSp(36f),
                lineHeight = designSp(44f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(u * 16f))
            Text(
                text = value,
                color = ink.title,
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = designSp(36f),
                    lineHeight = designSp(44f),
                    fontFeatureSettings = TABULAR_NUMBERS,
                ),
                maxLines = 1,
            )
        }
        if (!detail.isNullOrBlank()) {
            Spacer(Modifier.height(u * 4f))
            Text(
                text = detail,
                color = ink.secondary,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = designSp(29f),
                lineHeight = designSp(38f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Clickable native row for the "En boucle" obsession track inside SettingsGroup. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ObsessionRow(
    track: Track,
    detail: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val u = designUnit()
    val ink = rememberListInk()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(
                pressedScale = 0.975f,
                highlightAlpha = LIST_ROW_PRESS_ALPHA,
                highlightRadius = LIST_ROW_PRESS_RADIUS,
                highlightOutset = (-4).dp,
                highlightInsetY = 2.dp,
            )
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = u * 28f, vertical = u * 22f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 24f),
    ) {
        val coverSize = u * 100f
        AlbumArt(
            uri = track.artworkUri,
            contentDescription = track.album,
            shape = AuraShapes.AlbumCover,
            modifier = Modifier.size(coverSize),
            targetSizeDp = coverSize,
            cacheKey = track.albumId.toString(),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = remember(track.title) { com.ikko.aura.reco.TrackCredits.cleanTitle(track.title) },
                color = ink.title,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = designSp(36f),
                lineHeight = designSp(44f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${track.artist} · $detail",
                color = ink.secondary,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = designSp(29f),
                lineHeight = designSp(38f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun statsAlbumTarget(album: Album, tracksOf: (Long) -> List<Track>): LibraryContextTarget =
    if (album.remoteId != null) {
        LibraryContextTarget.RemoteAlbumTarget(album.remoteId, album.title, album.artist, album.artworkUri?.toString())
    } else {
        LibraryContextTarget.AlbumTarget(album, tracksOf(album.id))
    }
