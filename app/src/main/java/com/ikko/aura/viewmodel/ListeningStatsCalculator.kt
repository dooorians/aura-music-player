package com.ikko.aura.viewmodel

import androidx.compose.runtime.Immutable
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ArtistIdentityEntity
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.ListenEntity
import com.ikko.aura.reco.Outcome
import com.ikko.aura.reco.SongFeaturesEntity
import com.ikko.aura.reco.TrackIdentity
import com.ikko.aura.reco.TrackStatsEntity
import com.ikko.aura.reco.TrackTagsEntity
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
data class DecadeStat(
    val decade: Int,
    val label: String,
    val playedMs: Long,
    val percent: Int,
)

@Immutable
data class CountryStat(
    val code: String,
    val name: String,
    val percent: Int,
    val artistCount: Int,
)

@Immutable
data class GenreStat(
    val name: String,
    val fraction: Float,
    val percent: Int,
)

@Immutable
data class DiscoveryStat(
    /** Share of listens in the period belonging to tracks first heard in this period (0..100). */
    val discoveryPercent: Int,
    val newArtists: Int,
    val newTracks: Int,
)

@Immutable
data class RecordDayStat(
    val detailLabel: String,
    val playedMs: Long,
    val listens: Int,
)

@Immutable
data class ObsessionStat(
    val track: Track,
    val replays: Int,
    val listens: Int,
)

@Immutable
data class SoundProfileStat(
    val avgBpm: Int?,
    val moodLabel: String?,
    val energyPercent: Int?,
)

@Immutable
data class PeriodStatsSnapshot(
    val period: StatsPeriod = StatsPeriod.WEEK,
    val totalMs: Long = 0L,
    val listenCount: Int = 0,
    val uniqueTracks: Int = 0,
    val uniqueArtists: Int = 0,
    val buckets: List<StatsBucket> = emptyList(),
    /** 24 hourly buckets (0h..23h) inspired by Last.fm's Listening Clock. */
    val hourlyBuckets: List<StatsBucket> = emptyList(),
    val peakHourLabel: String = "",
    val streakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val completionPercent: Int? = null,
    val discovery: DiscoveryStat? = null,
    val recordDay: RecordDayStat? = null,
    val obsession: ObsessionStat? = null,
    val topArtists: List<RankedArtistStat> = emptyList(),
    val topTracks: List<RankedTrackStat> = emptyList(),
    val topAlbums: List<RankedAlbumStat> = emptyList(),
    val decades: List<DecadeStat> = emptyList(),
    val averageYear: Int? = null,
    val topCountries: List<CountryStat> = emptyList(),
    val topGenres: List<GenreStat> = emptyList(),
    val soundProfile: SoundProfileStat? = null,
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
 * Pure aggregation engine turning on-device `reco_listens`, `track_stats`, `track_tags`,
 * `artist_identity`, and `song_features` into Last.fm / ListenBrainz / Wrapped-inspired snapshots.
 */
object ListeningStatsCalculator {

    private const val MIN_MEANINGFUL_PLAY_MS = 10_000L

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
        trackTags: List<TrackTagsEntity> = emptyList(),
        artistIdentities: List<ArtistIdentityEntity> = emptyList(),
        songFeatures: List<SongFeaturesEntity> = emptyList(),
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
        val tagsByTrackId = trackTags.associateBy { it.trackId }
        val identityByArtistKey = artistIdentities.associateBy { it.artistKey }
        val featuresByIdentity = songFeatures.associateBy { it.identity }

        // Earliest meaningful listen per track & per artist across all recorded history (for Last.fm discovery rate).
        val firstTrackListenMs = HashMap<String, Long>()
        val firstArtistListenMs = HashMap<String, Long>()
        for (l in listens) {
            if (l.playedMs < MIN_MEANINGFUL_PLAY_MS) continue
            val prevT = firstTrackListenMs[l.trackId]
            if (prevT == null || l.endedAtMs < prevT) firstTrackListenMs[l.trackId] = l.endedAtMs
            val aKey = artistKeyOf(l.artist)
            if (aKey.isNotEmpty()) {
                val prevA = firstArtistListenMs[aKey]
                if (prevA == null || l.endedAtMs < prevA) firstArtistListenMs[aKey] = l.endedAtMs
            }
        }

        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val (currentStreak, longestStreak) = computeStreaks(listens, today, zone)

        fun snapshotFor(period: StatsPeriod) = buildPeriod(
            period = period,
            allListens = listens,
            trackStats = trackStats,
            statsByTrackId = statsByTrackId,
            tagsByTrackId = tagsByTrackId,
            identityByArtistKey = identityByArtistKey,
            featuresByIdentity = featuresByIdentity,
            firstTrackListenMs = firstTrackListenMs,
            firstArtistListenMs = firstArtistListenMs,
            trackById = trackById,
            artistIdByKey = artistIdByKey,
            albumById = albumById,
            albumByKey = albumByKey,
            currentStreak = currentStreak,
            longestStreak = longestStreak,
            today = today,
            zone = zone,
        )

        return ListeningStatsUiState(
            loaded = true,
            week = snapshotFor(StatsPeriod.WEEK),
            month = snapshotFor(StatsPeriod.MONTH),
            all = snapshotFor(StatsPeriod.ALL),
        )
    }

    private fun buildPeriod(
        period: StatsPeriod,
        allListens: List<ListenEntity>,
        trackStats: List<TrackStatsEntity>,
        statsByTrackId: Map<String, TrackStatsEntity>,
        tagsByTrackId: Map<String, TrackTagsEntity>,
        identityByArtistKey: Map<String, ArtistIdentityEntity>,
        featuresByIdentity: Map<String, SongFeaturesEntity>,
        firstTrackListenMs: Map<String, Long>,
        firstArtistListenMs: Map<String, Long>,
        trackById: Map<String, Track>,
        artistIdByKey: Map<String, Long>,
        albumById: Map<Long, Album>,
        albumByKey: Map<String, Album>,
        currentStreak: Int,
        longestStreak: Int,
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

        val inPeriod = if (periodDays > 0) allListens.filter { it.endedAtMs >= windowStartMs } else allListens
        val meaningful = inPeriod.filter { it.playedMs >= MIN_MEANINGFUL_PLAY_MS }
        val totalMs = meaningful.sumOf { it.playedMs.coerceAtLeast(0L) }
        val listenCount = meaningful.size
        val uniqueTracks = meaningful.mapTo(HashSet()) { it.trackId }.size
        val uniqueArtists = meaningful.mapNotNullTo(HashSet()) { artistKeyOf(it.artist).takeIf { k -> k.isNotEmpty() } }.size

        val buckets = when (period) {
            StatsPeriod.WEEK -> buildDailyBuckets(meaningful, today, days = 7, zone = zone, useWeekdayShort = true)
            StatsPeriod.MONTH -> buildDailyBuckets(meaningful, today, days = 30, zone = zone, useWeekdayShort = false)
            StatsPeriod.ALL -> buildMonthlyBuckets(meaningful, today, zone = zone)
        }

        // Last.fm Listening Clock: 24 hourly buckets (0h..23h).
        val hourMs = LongArray(24)
        val hourCounts = IntArray(24)
        for (l in meaningful) {
            val h = Instant.ofEpochMilli(l.endedAtMs).atZone(zone).hour
            hourMs[h] += l.playedMs.coerceAtLeast(0L)
            hourCounts[h]++
        }
        val hourlyBuckets = (0 until 24).map { h ->
            val next = (h + 1) % 24
            StatsBucket(
                shortLabel = "${h}h",
                detailLabel = "${h}h–${next}h",
                playedMs = hourMs[h],
                listens = hourCounts[h],
            )
        }
        val peakHour = if (meaningful.isNotEmpty()) (0 until 24).maxByOrNull { hourMs[it] } else null
        val peakHourLabel = peakHour?.let { "${it}h" }.orEmpty()

        // Completion rate across completed, partial, and skipped outcomes.
        var completed = 0
        var judged = 0
        for (l in inPeriod) {
            when (l.outcome) {
                Outcome.COMPLETED.name -> { completed++; judged++ }
                Outcome.PARTIAL.name, Outcome.SKIPPED.name, Outcome.SKIPPED_EARLY.name -> judged++
            }
        }
        val completionPercent = if (judged > 0) ((completed * 100.0) / judged).roundToInt() else null

        // Last.fm Discovery rate (meaningful on 7J / 30J when prior listening history exists before the window).
        val hasHistoryBeforeWindow = periodDays > 0 && allListens.any { it.playedMs >= MIN_MEANINGFUL_PLAY_MS && it.endedAtMs < windowStartMs }
        val discovery = if (hasHistoryBeforeWindow && meaningful.isNotEmpty()) {
            var discoveryListens = 0
            val newTrackSet = HashSet<String>()
            val newArtistSet = HashSet<String>()
            for (l in meaningful) {
                if ((firstTrackListenMs[l.trackId] ?: Long.MAX_VALUE) >= windowStartMs) {
                    discoveryListens++
                    newTrackSet += l.trackId
                }
                val aKey = artistKeyOf(l.artist)
                if (aKey.isNotEmpty() && (firstArtistListenMs[aKey] ?: Long.MAX_VALUE) >= windowStartMs) {
                    newArtistSet += aKey
                }
            }
            DiscoveryStat(
                discoveryPercent = ((discoveryListens * 100.0) / meaningful.size).roundToInt().coerceIn(0, 100),
                newArtists = newArtistSet.size,
                newTracks = newTrackSet.size,
            )
        } else {
            null
        }

        // Record day in the period (Last.fm / Wrapped highlight).
        val recordDay = computeRecordDay(meaningful, zone)

        // Top artists
        class ArtistAcc(var name: String, var ms: Long = 0L, var count: Int = 0)
        val artistAcc = HashMap<String, ArtistAcc>()
        for (l in meaningful) {
            val rawName = l.artist.trim().ifEmpty { continue }
            val key = artistKeyOf(rawName)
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
        class TrackAcc(var ms: Long = 0L, var count: Int = 0)
        val trackAcc = HashMap<String, TrackAcc>()
        for (l in meaningful) {
            val acc = trackAcc.getOrPut(l.trackId) { TrackAcc() }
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

        // Obsession / En boucle (Wrapped): highest replay/manual-repeat track active in this period.
        val obsession = trackAcc.entries
            .mapNotNull { (id, acc) ->
                val resolved = trackById[id] ?: return@mapNotNull null
                val st = statsByTrackId[id]
                val replays = st?.replayCount ?: 0
                val score = replays * 4 + (st?.manualStartCount ?: 0) + acc.count
                if (acc.count < 2 && replays == 0) null
                else Triple(ObsessionStat(resolved, replays, acc.count), score, acc.ms)
            }
            .maxWithOrNull(compareBy<Triple<ObsessionStat, Int, Long>> { it.second }.thenBy { it.third })
            ?.first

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

        // ListenBrainz Era + Wrapped Listening Age: decades & weighted average release year.
        val decadeMs = HashMap<Int, Long>()
        var weightedYearSum = 0.0
        var weightedYearWeight = 0.0
        for (l in meaningful) {
            val rawYear = tagsByTrackId[l.trackId]?.originalYear?.takeIf { it in 1940..2035 }
                ?: trackById[l.trackId]?.year?.takeIf { it in 1940..2035 }
                ?: l.year.takeIf { it in 1940..2035 }
                ?: continue
            val dec = (rawYear / 10) * 10
            decadeMs[dec] = (decadeMs[dec] ?: 0L) + l.playedMs
            weightedYearSum += rawYear.toDouble() * l.playedMs.toDouble()
            weightedYearWeight += l.playedMs.toDouble()
        }
        val totalDecadeMs = decadeMs.values.sum().coerceAtLeast(1L)
        val decades = decadeMs.entries
            .sortedBy { it.key }
            .map { (dec, ms) ->
                val shortDec = if (dec >= 2000) "${dec}s" else "${dec % 100}s"
                DecadeStat(
                    decade = dec,
                    label = shortDec,
                    playedMs = ms,
                    percent = ((ms.toDouble() / totalDecadeMs.toDouble()) * 100.0).roundToInt(),
                )
            }
        val averageYear = if (weightedYearWeight > 0.0) (weightedYearSum / weightedYearWeight).roundToInt() else null

        // ListenBrainz Artist Origins: MusicBrainz countries weighted by listening time.
        val countryMs = HashMap<String, Long>()
        val countryArtists = HashMap<String, MutableSet<String>>()
        for (l in meaningful) {
            val aKey = artistKeyOf(l.artist)
            if (aKey.isEmpty()) continue
            val code = identityByArtistKey[aKey]?.country?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.length == 2 } ?: continue
            countryMs[code] = (countryMs[code] ?: 0L) + l.playedMs
            countryArtists.getOrPut(code) { HashSet() }.add(aKey)
        }
        val totalCountryMs = countryMs.values.sum().coerceAtLeast(1L)
        val topCountries = countryMs.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { (code, ms) ->
                CountryStat(
                    code = code,
                    name = countryDisplayNameFr(code),
                    percent = ((ms.toDouble() / totalCountryMs.toDouble()) * 100.0).roundToInt(),
                    artistCount = countryArtists[code]?.size ?: 0,
                )
            }

        // Top genres weighted by listening duration (track_stats.genres + track_tags.genres + artist_identity.tags).
        val genreMs = HashMap<String, Long>()
        for (l in meaningful) {
            val stats = statsByTrackId[l.trackId]
            val tags = tagsByTrackId[l.trackId]
            val aId = identityByArtistKey[artistKeyOf(l.artist)]
            val rawGenres = buildList {
                stats?.genres?.split(',')?.forEach { g ->
                    val cleaned = g.trim()
                    if (cleaned.isNotEmpty()) add(cleaned)
                }
                if (isEmpty()) {
                    tags?.genres?.split('\u0000', ',')?.forEach { g ->
                        val cleaned = g.trim()
                        if (cleaned.isNotEmpty()) add(cleaned)
                    }
                }
                if (isEmpty()) {
                    aId?.tags?.split('\u0000')?.take(2)?.forEach { g ->
                        val cleaned = g.trim()
                        if (cleaned.isNotEmpty()) add(cleaned)
                    }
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
        val genreTopRaw = genreMs.entries.sortedByDescending { it.value }.take(5)
        val genreTotal = genreTopRaw.sumOf { it.value }.coerceAtLeast(1L)
        val topGenres = genreTopRaw.map { (name, weight) ->
            val frac = (weight.toDouble() / genreTotal.toDouble()).toFloat()
            GenreStat(name = name, fraction = frac, percent = (frac * 100f).roundToInt())
        }

        // Wrapped Sound Profile: weighted average BPM, energy & mood from track_tags + song_features.
        val soundProfile = computeSoundProfile(meaningful, tagsByTrackId, featuresByIdentity)

        return PeriodStatsSnapshot(
            period = period,
            totalMs = totalMs,
            listenCount = listenCount,
            uniqueTracks = uniqueTracks,
            uniqueArtists = uniqueArtists,
            buckets = buckets,
            hourlyBuckets = hourlyBuckets,
            peakHourLabel = peakHourLabel,
            streakDays = currentStreak,
            longestStreakDays = longestStreak,
            completionPercent = completionPercent,
            discovery = discovery,
            recordDay = recordDay,
            obsession = obsession,
            topArtists = topArtists,
            topTracks = topTracks,
            topAlbums = topAlbums,
            decades = decades,
            averageYear = averageYear,
            topCountries = topCountries,
            topGenres = topGenres,
            soundProfile = soundProfile,
        )
    }

    private fun computeSoundProfile(
        meaningful: List<ListenEntity>,
        tagsByTrackId: Map<String, TrackTagsEntity>,
        featuresByIdentity: Map<String, SongFeaturesEntity>,
    ): SoundProfileStat? {
        var bpmSum = 0.0
        var bpmWeight = 0.0
        var energySum = 0.0
        var valenceSum = 0.0
        var feelWeight = 0.0
        for (l in meaningful) {
            val w = l.playedMs.toDouble()
            val feat = featuresByIdentity[TrackIdentity.canonicalKey(l.artist, l.title)]
            val bpm = tagsByTrackId[l.trackId]?.bpm?.takeIf { it in 45.0..220.0 }
                ?: feat?.feelTempo?.takeIf { it in 45.0..220.0 }
                ?: feat?.bpm?.takeIf { it in 45.0..220.0 }
                ?: feat?.probeBpm?.takeIf { it in 45.0..220.0 }
            if (bpm != null) {
                bpmSum += bpm * w
                bpmWeight += w
            }
            if (feat != null && feat.felt == 1 && (feat.feelEnergy > 0.0 || feat.feelValence > 0.0)) {
                energySum += feat.feelEnergy * w
                valenceSum += feat.feelValence * w
                feelWeight += w
            }
        }
        val avgBpm = if (bpmWeight > 0.0) (bpmSum / bpmWeight).roundToInt() else null
        val energyPct = if (feelWeight > 0.0) ((energySum / feelWeight) * 100.0).roundToInt().coerceIn(0, 100) else null
        val moodLabel = if (feelWeight > 0.0) {
            val energy = energySum / feelWeight
            val valence = valenceSum / feelWeight
            when {
                energy >= 0.62 && valence >= 0.55 -> "Lumineux & énergique"
                energy >= 0.62 -> "Intense & tendu"
                valence >= 0.55 -> "Doux & solaire"
                energy <= 0.40 -> "Calme & nocturne"
                else -> "Nuancé & mélancolique"
            }
        } else null
        if (avgBpm == null && moodLabel == null) return null
        return SoundProfileStat(avgBpm = avgBpm, moodLabel = moodLabel, energyPercent = energyPct)
    }

    private fun computeRecordDay(meaningful: List<ListenEntity>, zone: ZoneId): RecordDayStat? {
        if (meaningful.isEmpty()) return null
        val msByDay = HashMap<LocalDate, Long>()
        val countByDay = HashMap<LocalDate, Int>()
        for (l in meaningful) {
            val d = Instant.ofEpochMilli(l.endedAtMs).atZone(zone).toLocalDate()
            msByDay[d] = (msByDay[d] ?: 0L) + l.playedMs
            countByDay[d] = (countByDay[d] ?: 0) + 1
        }
        val best = msByDay.entries.maxByOrNull { it.value } ?: return null
        val d = best.key
        val dowIdx = d.dayOfWeek.value - 1
        val monthShort = MONTH_SHORT_FR[d.monthValue - 1]
        return RecordDayStat(
            detailLabel = "${DAY_DETAIL_FR[dowIdx]} ${d.dayOfMonth} $monthShort",
            playedMs = best.value,
            listens = countByDay[d] ?: 0,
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
            val dowIdx = d.dayOfWeek.value - 1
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

    internal fun computeStreaks(
        listens: List<ListenEntity>,
        today: LocalDate,
        zone: ZoneId,
    ): Pair<Int, Int> {
        val activeDays = HashSet<LocalDate>()
        for (l in listens) {
            if (l.playedMs >= MIN_MEANINGFUL_PLAY_MS) {
                activeDays += Instant.ofEpochMilli(l.endedAtMs).atZone(zone).toLocalDate()
            }
        }
        if (activeDays.isEmpty()) return 0 to 0

        val current = run {
            var cursor = when {
                today in activeDays -> today
                today.minusDays(1) in activeDays -> today.minusDays(1)
                else -> return@run 0
            }
            var count = 0
            while (cursor in activeDays) {
                count++
                cursor = cursor.minusDays(1)
            }
            count
        }

        val sorted = activeDays.sorted()
        var longest = 1
        var run = 1
        for (i in 1 until sorted.size) {
            if (sorted[i] == sorted[i - 1].plusDays(1)) {
                run++
                if (run > longest) longest = run
            } else {
                run = 1
            }
        }
        return current to longest
    }

    private fun artistKeyOf(artist: String): String =
        ArtistNames.primaryKey(artist).ifEmpty { artist.trim().lowercase(Locale.ROOT) }

    private fun albumKeyOf(title: String, artist: String): String =
        "${title.trim().lowercase(Locale.ROOT)}|${ArtistNames.primaryKey(artist)}"

    private fun countryDisplayNameFr(code: String): String {
        val display = Locale("", code).getDisplayCountry(Locale.FRANCE)
        return display.ifBlank { code }
    }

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
