package com.ikko.aura.viewmodel

import androidx.compose.runtime.Immutable
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.ListenEntity
import com.ikko.aura.reco.Outcome
import com.ikko.aura.reco.TrackStatsEntity
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

enum class StatsPeriod(val label: String) {
    WEEK("7J"),
    MONTH("30J"),
    ALL("Tout"),
}

@Immutable
data class StatsBucket(
    val shortLabel: String,
    val detailLabel: String,
    val playedMs: Long,
    val listens: Int,
)

@Immutable
data class RankedArtistStat(
    val name: String,
    val localArtistId: Long?,
    val playedMs: Long,
    val listenCount: Int,
)

@Immutable
data class RankedTrackStat(
    val track: Track,
    val playedMs: Long,
    val listenCount: Int,
)

@Immutable
data class RankedAlbumStat(
    val album: Album,
    val playedMs: Long,
    val listenCount: Int,
)

@Immutable
data class TimeSlotStat(
    val label: String,
    val fraction: Float,
    val percent: Int,
)

@Immutable
data class GenreStat(
    val name: String,
    val fraction: Float,
    val percent: Int,
)

@Immutable
data class PeriodStatsSnapshot(
    val period: StatsPeriod = StatsPeriod.WEEK,
    val totalMs: Long = 0L,
    val listenCount: Int = 0,
    val uniqueTracks: Int = 0,
    /** Percentage change vs previous period (only for WEEK / MONTH when prior window >= 1 min). */
    val deltaPercent: Int? = null,
    val buckets: List<StatsBucket> = emptyList(),
    val streakDays: Int = 0,
    val peakSlotLabel: String = "—",
    val peakHourLabel: String = "",
    val completionPercent: Int? = null,
    val topArtists: List<RankedArtistStat> = emptyList(),
    val topTracks: List<RankedTrackStat> = emptyList(),
    val topAlbums: List<RankedAlbumStat> = emptyList(),
    val timeOfDay: List<TimeSlotStat> = emptyList(),
    val topGenres: List<GenreStat> = emptyList(),
)

@Immutable
data class ListeningStatsUiState(
    val loaded: Boolean = false,
    val week: PeriodStatsSnapshot = PeriodStatsSnapshot(StatsPeriod.WEEK),
    val month: PeriodStatsSnapshot = PeriodStatsSnapshot(StatsPeriod.MONTH),
    val all: PeriodStatsSnapshot = PeriodStatsSnapshot(StatsPeriod.ALL),
) {
    fun forPeriod(period: StatsPeriod): PeriodStatsSnapshot = when (period) {
        StatsPeriod.WEEK -> week
        StatsPeriod.MONTH -> month
        StatsPeriod.ALL -> all
    }
}

/**
 * Pure aggregation engine turning on-device `reco_listens` + `track_stats` into ready-to-render
 * snapshots for 7J, 30J, and Tout without blocking the main thread.
 */
object ListeningStatsCalculator {

    private const val MIN_MEANINGFUL_PLAY_MS = 10_000L
    private const val MIN_DELTA_BASELINE_MS = 60_000L

    private val DAY_SHORT_FR = arrayOf("L", "M", "M", "J", "V", "S", "D")
    private val DAY_DETAIL_FR = arrayOf("Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim")
    private val MONTH_SHORT_FR = arrayOf(
        "Jan", "Fév", "Mar", "Avr", "Mai", "Juin",
        "Juil", "Août", "Sep", "Oct", "Nov", "Déc",
    )
    private val MONTH_FULL_FR = arrayOf(
        "Janvier", "Février", "Mars", "Avril", "Mai", "Juin",
        "Juillet", "Août", "Septembre", "Octobre", "Novembre", "Décembre",
    )

    fun compute(
        listens: List<ListenEntity>,
        trackStats: List<TrackStatsEntity>,
        localTracks: List<Track>,
        knownStreamedTracks: List<Track>,
        localAlbums: List<Album>,
        localArtists: List<Artist>,
        nowMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): ListeningStatsUiState {
        val trackById = HashMap<String, Track>(localTracks.size + knownStreamedTracks.size)
        for (t in knownStreamedTracks) trackById[t.id] = t
        for (t in localTracks) trackById[t.id] = t

        val artistIdByKey = HashMap<String, Long>(localArtists.size)
        for (a in localArtists) {
            val k = ArtistNames.primaryKey(a.name)
            if (k.isNotEmpty() && k !in artistIdByKey) artistIdByKey[k] = a.id
        }

        val albumById = localAlbums.associateBy { it.id }
        val albumByKey = HashMap<String, Album>(localAlbums.size)
        for (al in localAlbums) {
            val k = albumKeyOf(al.title, al.artist)
            if (k !in albumByKey) albumByKey[k] = al
        }

        val statsByTrackId = trackStats.associateBy { it.trackId }
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val streak = computeStreakDays(listens, today, zone)

        return ListeningStatsUiState(
            loaded = true,
            week = buildPeriod(
                period = StatsPeriod.WEEK,
                allListens = listens,
                trackStats = trackStats,
                statsByTrackId = statsByTrackId,
                trackById = trackById,
                artistIdByKey = artistIdByKey,
                albumById = albumById,
                albumByKey = albumByKey,
                streakDays = streak,
                today = today,
                zone = zone,
            ),
            month = buildPeriod(
                period = StatsPeriod.MONTH,
                allListens = listens,
                trackStats = trackStats,
                statsByTrackId = statsByTrackId,
                trackById = trackById,
                artistIdByKey = artistIdByKey,
                albumById = albumById,
                albumByKey = albumByKey,
                streakDays = streak,
                today = today,
                zone = zone,
            ),
            all = buildPeriod(
                period = StatsPeriod.ALL,
                allListens = listens,
                trackStats = trackStats,
                statsByTrackId = statsByTrackId,
                trackById = trackById,
                artistIdByKey = artistIdByKey,
                albumById = albumById,
                albumByKey = albumByKey,
                streakDays = streak,
                today = today,
                zone = zone,
            ),
        )
    }

    private fun buildPeriod(
        period: StatsPeriod,
        allListens: List<ListenEntity>,
        trackStats: List<TrackStatsEntity>,
        statsByTrackId: Map<String, TrackStatsEntity>,
        trackById: Map<String, Track>,
        artistIdByKey: Map<String, Long>,
        albumById: Map<Long, Album>,
        albumByKey: Map<String, Album>,
        streakDays: Int,
        today: LocalDate,
        zone: ZoneId,
    ): PeriodStatsSnapshot {
        val periodDays = when (period) {
            StatsPeriod.WEEK -> 7
            StatsPeriod.MONTH -> 30
            StatsPeriod.ALL -> 0
        }

        val windowStartMs = if (periodDays > 0) {
            today.minusDays((periodDays - 1).toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
        } else {
            Long.MIN_VALUE
        }
        val prevStartMs = if (periodDays > 0) {
            today.minusDays((periodDays * 2 - 1).toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
        } else {
            Long.MIN_VALUE
        }

        val inPeriod = if (periodDays > 0) {
            allListens.filter { it.endedAtMs >= windowStartMs }
        } else {
            allListens
        }

        val meaningful = inPeriod.filter { it.playedMs >= MIN_MEANINGFUL_PLAY_MS }
        val totalMs = meaningful.sumOf { it.playedMs.coerceAtLeast(0L) }
        val listenCount = meaningful.size
        val uniqueTracks = meaningful.mapTo(HashSet()) { it.trackId }.size

        val deltaPercent = if (periodDays > 0) {
            val prevMs = allListens
                .filter { it.endedAtMs in prevStartMs until windowStartMs && it.playedMs >= MIN_MEANINGFUL_PLAY_MS }
                .sumOf { it.playedMs.coerceAtLeast(0L) }
            if (prevMs >= MIN_DELTA_BASELINE_MS) {
                (((totalMs - prevMs).toDouble() / prevMs.toDouble()) * 100.0).roundToInt().coerceIn(-99, 999)
            } else {
                null
            }
        } else {
            null
        }

        val buckets = when (period) {
            StatsPeriod.WEEK -> buildDailyBuckets(meaningful, today, days = 7, zone = zone, useWeekdayShort = true)
            StatsPeriod.MONTH -> buildDailyBuckets(meaningful, today, days = 30, zone = zone, useWeekdayShort = false)
            StatsPeriod.ALL -> buildMonthlyBuckets(meaningful, today, zone = zone)
        }

        // Completion rate across completed, partial, and skipped outcomes (ignoring external interruptions).
        var completed = 0
        var judged = 0
        for (l in inPeriod) {
            when (l.outcome) {
                Outcome.COMPLETED.name -> { completed++; judged++ }
                Outcome.PARTIAL.name, Outcome.SKIPPED.name, Outcome.SKIPPED_EARLY.name -> judged++
            }
        }
        val completionPercent = if (judged > 0) ((completed * 100.0) / judged).roundToInt() else null

        // Time-of-day distribution & peak hour from real timestamps.
        val hourCounts = IntArray(24)
        val slotMs = LongArray(4) // 0=Matin(5-11), 1=Aprem(12-17), 2=Soir(18-22), 3=Nuit(23-4)
        for (l in meaningful) {
            val hour = Instant.ofEpochMilli(l.endedAtMs).atZone(zone).hour
            hourCounts[hour]++
            slotMs[slotIndexOf(hour)] += l.playedMs.coerceAtLeast(0L)
        }
        val totalSlotMs = slotMs.sum()
        val slotLabels = arrayOf("Matin", "Après-midi", "Soir", "Nuit")
        val timeOfDay = if (totalSlotMs > 0L) {
            (0 until 4).map { idx ->
                val frac = (slotMs[idx].toDouble() / totalSlotMs.toDouble()).toFloat()
                TimeSlotStat(slotLabels[idx], frac, (frac * 100f).roundToInt())
            }
        } else {
            emptyList()
        }
        val peakSlotIdx = if (totalSlotMs > 0L) (0 until 4).maxByOrNull { slotMs[it] } else null
        val peakSlotLabel = peakSlotIdx?.let { slotLabels[it] } ?: "—"
        val peakHour = if (meaningful.isNotEmpty()) (0 until 24).maxByOrNull { hourCounts[it] } else null
        val peakHourLabel = peakHour?.let { "${it}h" }.orEmpty()

        // Top artists
        class ArtistAcc(var name: String, var ms: Long = 0L, var count: Int = 0)
        val artistAcc = HashMap<String, ArtistAcc>()
        for (l in meaningful) {
            val rawName = l.artist.trim().ifEmpty { continue }
            val key = ArtistNames.primaryKey(rawName).ifEmpty { rawName.lowercase(Locale.ROOT) }
            val acc = artistAcc.getOrPut(key) { ArtistAcc(rawName) }
            acc.ms += l.playedMs
            acc.count++
        }
        val topArtists = artistAcc.entries
            .sortedWith(compareByDescending<Map.Entry<String, ArtistAcc>> { it.value.ms }.thenByDescending { it.value.count })
            .take(8)
            .map { (key, acc) ->
                RankedArtistStat(
                    name = acc.name,
                    localArtistId = artistIdByKey[key],
                    playedMs = acc.ms,
                    listenCount = acc.count,
                )
            }

        // Top tracks
        class TrackAcc(val sample: ListenEntity, var ms: Long = 0L, var count: Int = 0)
        val trackAcc = HashMap<String, TrackAcc>()
        for (l in meaningful) {
            val acc = trackAcc.getOrPut(l.trackId) { TrackAcc(l) }
            acc.ms += l.playedMs
            acc.count++
        }
        val topTracks = trackAcc.entries
            .sortedWith(compareByDescending<Map.Entry<String, TrackAcc>> { it.value.ms }.thenByDescending { it.value.count })
            .take(10)
            .mapNotNull { (id, acc) ->
                val resolved = trackById[id] ?: return@mapNotNull null
                RankedTrackStat(track = resolved, playedMs = acc.ms, listenCount = acc.count)
            }

        // Top albums
        class AlbumAcc(val album: Album, var ms: Long = 0L, var count: Int = 0)
        val albumAcc = HashMap<Long, AlbumAcc>()
        for (l in meaningful) {
            val track = trackById[l.trackId]
            val resolvedAlbum = track?.let { t ->
                albumById[t.albumId] ?: albumByKey[albumKeyOf(t.album, t.artist)] ?: if (t.album.isNotBlank()) {
                    Album(
                        id = t.albumId,
                        title = t.album,
                        artist = t.artist,
                        artistId = t.artistId,
                        artworkUri = t.artworkUri,
                        trackCount = 0,
                        year = t.year,
                        remoteId = t.remoteAlbumId,
                    )
                } else null
            } ?: albumByKey[albumKeyOf(l.album, l.artist)]
            if (resolvedAlbum != null && resolvedAlbum.title.isNotBlank()) {
                val acc = albumAcc.getOrPut(resolvedAlbum.id) { AlbumAcc(resolvedAlbum) }
                acc.ms += l.playedMs
                acc.count++
            }
        }
        val topAlbums = albumAcc.values
            .sortedWith(compareByDescending<AlbumAcc> { it.ms }.thenByDescending { it.count })
            .take(8)
            .map { RankedAlbumStat(album = it.album, playedMs = it.ms, listenCount = it.count) }

        // Top genres weighted by listening duration in the period (fallback to trackStats on ALL if needed).
        val genreMs = HashMap<String, Long>()
        for (l in meaningful) {
            val stats = statsByTrackId[l.trackId]
            val rawGenres = buildList {
                stats?.genres?.split(',')?.forEach { g ->
                    val cleaned = g.trim()
                    if (cleaned.isNotEmpty()) add(cleaned)
                }
            }
            if (rawGenres.isNotEmpty()) {
                val share = l.playedMs / rawGenres.size
                for (g in rawGenres) {
                    val label = g.replaceFirstChar { c -> if (c.isLowerCase()) c.titlecase(Locale.FRANCE) else c.toString() }
                    genreMs[label] = (genreMs[label] ?: 0L) + share
                }
            }
        }
        if (genreMs.isEmpty() && period == StatsPeriod.ALL) {
            for (s in trackStats) {
                if (s.playCount <= 0 || s.genres.isBlank()) continue
                for (g in s.genres.split(',')) {
                    val cleaned = g.trim()
                    if (cleaned.isEmpty()) continue
                    val label = cleaned.replaceFirstChar { c -> if (c.isLowerCase()) c.titlecase(Locale.FRANCE) else c.toString() }
                    genreMs[label] = (genreMs[label] ?: 0L) + s.playCount.toLong()
                }
            }
        }
        val genreTopRaw = genreMs.entries.sortedByDescending { it.value }.take(4)
        val genreTotal = genreTopRaw.sumOf { it.value }.coerceAtLeast(1L)
        val topGenres = genreTopRaw.map { (name, weight) ->
            val frac = (weight.toDouble() / genreTotal.toDouble()).toFloat()
            GenreStat(name = name, fraction = frac, percent = (frac * 100f).roundToInt())
        }

        return PeriodStatsSnapshot(
            period = period,
            totalMs = totalMs,
            listenCount = listenCount,
            uniqueTracks = uniqueTracks,
            deltaPercent = deltaPercent,
            buckets = buckets,
            streakDays = streakDays,
            peakSlotLabel = peakSlotLabel,
            peakHourLabel = peakHourLabel,
            completionPercent = completionPercent,
            topArtists = topArtists,
            topTracks = topTracks,
            topAlbums = topAlbums,
            timeOfDay = timeOfDay,
            topGenres = topGenres,
        )
    }

    private fun buildDailyBuckets(
        listens: List<ListenEntity>,
        today: LocalDate,
        days: Int,
        zone: ZoneId,
        useWeekdayShort: Boolean,
    ): List<StatsBucket> {
        val msByDay = HashMap<LocalDate, Long>(days)
        val countByDay = HashMap<LocalDate, Int>(days)
        for (l in listens) {
            val d = Instant.ofEpochMilli(l.endedAtMs).atZone(zone).toLocalDate()
            msByDay[d] = (msByDay[d] ?: 0L) + l.playedMs.coerceAtLeast(0L)
            countByDay[d] = (countByDay[d] ?: 0) + 1
        }
        val start = today.minusDays((days - 1).toLong())
        return (0 until days).map { offset ->
            val d = start.plusDays(offset.toLong())
            val dowIdx = d.dayOfWeek.value - 1 // 0=Mon..6=Sun
            val monthShort = MONTH_SHORT_FR[d.monthValue - 1]
            val shortLabel = if (useWeekdayShort) DAY_SHORT_FR[dowIdx] else "${d.dayOfMonth} $monthShort"
            val detailLabel = "${DAY_DETAIL_FR[dowIdx]} ${d.dayOfMonth} $monthShort"
            StatsBucket(
                shortLabel = shortLabel,
                detailLabel = detailLabel,
                playedMs = msByDay[d] ?: 0L,
                listens = countByDay[d] ?: 0,
            )
        }
    }

    private fun buildMonthlyBuckets(
        listens: List<ListenEntity>,
        today: LocalDate,
        zone: ZoneId,
    ): List<StatsBucket> {
        val msByMonth = HashMap<YearMonth, Long>()
        val countByMonth = HashMap<YearMonth, Int>()
        var earliest = YearMonth.from(today).minusMonths(5)
        for (l in listens) {
            val ym = YearMonth.from(Instant.ofEpochMilli(l.endedAtMs).atZone(zone))
            msByMonth[ym] = (msByMonth[ym] ?: 0L) + l.playedMs.coerceAtLeast(0L)
            countByMonth[ym] = (countByMonth[ym] ?: 0) + 1
            if (ym.isBefore(earliest)) earliest = ym
        }
        val currentYm = YearMonth.from(today)
        val minStart = currentYm.minusMonths(11)
        val startYm = if (earliest.isBefore(minStart)) minStart else earliest
        val out = ArrayList<StatsBucket>()
        var cursor = startYm
        while (!cursor.isAfter(currentYm)) {
            val mIdx = cursor.monthValue - 1
            out += StatsBucket(
                shortLabel = MONTH_SHORT_FR[mIdx],
                detailLabel = "${MONTH_FULL_FR[mIdx]} ${cursor.year}",
                playedMs = msByMonth[cursor] ?: 0L,
                listens = countByMonth[cursor] ?: 0,
            )
            cursor = cursor.plusMonths(1)
        }
        return out
    }

    internal fun computeStreakDays(
        listens: List<ListenEntity>,
        today: LocalDate,
        zone: ZoneId,
    ): Int {
        val activeDays = HashSet<LocalDate>()
        for (l in listens) {
            if (l.playedMs >= MIN_MEANINGFUL_PLAY_MS) {
                activeDays += Instant.ofEpochMilli(l.endedAtMs).atZone(zone).toLocalDate()
            }
        }
        if (activeDays.isEmpty()) return 0
        var cursor = when {
            today in activeDays -> today
            today.minusDays(1) in activeDays -> today.minusDays(1)
            else -> return 0
        }
        var streak = 0
        while (cursor in activeDays) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    private fun slotIndexOf(hour: Int): Int = when (hour) {
        in 5..11 -> 0
        in 12..17 -> 1
        in 18..22 -> 2
        else -> 3
    }

    private fun albumKeyOf(title: String, artist: String): String =
        "${title.trim().lowercase(Locale.ROOT)}|${ArtistNames.primaryKey(artist)}"

    /** Formats a duration in ms cleanly in French: `"14h 32"`, `"48 min"`, `"0 min"`. */
    fun formatListeningTime(ms: Long): String {
        val totalMinutes = (ms.coerceAtLeast(0L) / 60_000L).toInt()
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins.toString().padStart(2, '0')}"
            hours > 0 -> "${hours}h"
            totalMinutes > 0 -> "$totalMinutes min"
            ms >= 1_000L -> "< 1 min"
            else -> "0 min"
        }
    }
}
