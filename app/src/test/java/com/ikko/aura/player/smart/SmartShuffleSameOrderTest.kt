package com.ikko.aura.player.smart

import com.ikko.aura.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** The faster order must be the original one, draw for draw: the original, copied as it was, is the reference. */
class SmartShuffleSameOrderTest {
    private val keys = listOf("", "C major", "A minor", "G major", "E minor", "D major", "F# minor", "Bb major", "nonsense", "C# major", "Eb minor")

    private fun library(n: Int, seed: Int): Pair<List<Track>, Map<String, TrackAnalysis?>> {
        val rnd = Random(seed)
        val tracks = (0 until n).map { i ->
            Track(
                id = "t$i", title = "Song $i", artist = listOf("Artist ${rnd.nextInt(12)}", "", "Artist ${rnd.nextInt(12)} feat. X", "A & B")[rnd.nextInt(4)],
                album = "Album", artistId = 0L, albumId = 0L, artworkUri = null, contentUri = android.net.TestUri.INSTANCE, durationMs = 200_000L,
            )
        }
        val analyses = tracks.associate { t ->
            t.id to if (rnd.nextInt(5) == 0) null else TrackAnalysis(
                status = if (rnd.nextInt(12) == 0) "pending" else TrackAnalysis.STATUS_READY,
                bpm = if (rnd.nextInt(10) == 0) 0.0 else 60.0 + rnd.nextDouble() * 120.0,
                key = keys[rnd.nextInt(keys.size)],
                keyConfidence = rnd.nextDouble(),
                energyCurve = if (rnd.nextInt(8) == 0) emptyList() else (0 until 1 + rnd.nextInt(40)).map { EnergySample(it.toDouble(), rnd.nextDouble()) },
            )
        }
        return tracks to analyses
    }

    @Test fun theSameOrderAsTheOriginalForTheSameDraws() {
        for (seed in 0 until 300) {
            val n = listOf(3, 4, 7, 50, 97, 300, 1_700)[seed % 7]
            val (tracks, analyses) = library(n, seed)
            val expected = reference(tracks, { analyses[it.id] }, Random(seed * 31 + 7)).map { it.id }
            val actual = SmartShuffle.order(tracks, { analyses[it.id] }, Random(seed * 31 + 7)).map { it.id }
            assertEquals("seed $seed, $n tracks", expected, actual)
        }
    }

    // ---- The original SmartShuffle.order, as it was (constants copied). ----
    private class Cue(val bpm: Double, val key: String, val headEnergy: Double?, val tailEnergy: Double?)

    private fun cueOf(a: TrackAnalysis?): Cue? {
        if (a == null || !a.isUsable) return null
        return Cue(a.bpm, trustedKey(a), a.energyCurve.headMean(), a.energyCurve.tailMean())
    }

    private fun List<EnergySample>.headMean(): Double? =
        take((size * 0.15).toInt().coerceAtLeast(1)).takeIf { isNotEmpty() }?.map { it.energy }?.average()

    private fun List<EnergySample>.tailMean(): Double? =
        takeLast((size * 0.15).toInt().coerceAtLeast(1)).takeIf { isNotEmpty() }?.map { it.energy }?.average()

    private fun tempoScore(currentBpm: Double, nextBpm: Double): Double {
        val aligned = alignTempoOctave(currentBpm, nextBpm)
        if (currentBpm <= 0 || aligned <= 0) return 0.5
        val drift = abs(aligned - currentBpm) / currentBpm
        return (1.0 - drift / 0.25).coerceIn(0.0, 1.0)
    }

    private fun compatibility(current: Cue?, next: Cue?): Double {
        if (current == null || next == null) return 0.5
        val kScore = if (current.key.isBlank() || next.key.isBlank()) {
            0.5
        } else if (harmonicallyCompatible(current.key, next.key)) {
            1.0
        } else {
            val distance = keyDistance(current.key, next.key)
            if (distance == null) 0.5 else (1.0 - distance / 7.0).coerceIn(0.0, 1.0)
        }
        val eScore = run {
            val leaving = current.tailEnergy ?: return@run 0.5
            val arriving = next.headEnergy ?: return@run 0.5
            val louder = maxOf(leaving, arriving)
            if (louder <= 0.0) 0.5 else (1.0 - abs(leaving - arriving) / louder).coerceIn(0.0, 1.0)
        }
        return 0.5 * tempoScore(current.bpm, next.bpm) + 0.3 * kScore + 0.2 * eScore
    }

    private fun reference(tracks: List<Track>, analysisOf: (Track) -> TrackAnalysis?, random: Random): List<Track> {
        if (tracks.size <= 2) return tracks.shuffled(random)
        val cues = HashMap<String, Cue>(tracks.size)
        for (t in tracks) cueOf(analysisOf(t))?.let { cues[t.id] = it }
        val artistOf = HashMap<String, String>(tracks.size)
        for (t in tracks) artistOf[t.id] = com.ikko.aura.reco.ArtistNames.primaryKey(t.artist)
        val lastArtists = ArrayDeque<String>(2)
        fun spacing(t: Track): Double {
            val a = artistOf[t.id].orEmpty()
            if (a.isEmpty()) return 0.0
            return when (a) {
                lastArtists.lastOrNull() -> 0.6
                lastArtists.firstOrNull() -> 0.6 / 2
                else -> 0.0
            }
        }
        fun placed(t: Track) {
            lastArtists.addLast(artistOf[t.id].orEmpty())
            while (lastArtists.size > 2) lastArtists.removeFirst()
        }
        val remaining = ArrayList<Track>(tracks)
        fun removeAtFast(index: Int): Track {
            val picked = remaining[index]
            val last = remaining.removeAt(remaining.lastIndex)
            if (index < remaining.size) remaining[index] = last
            return picked
        }
        val seedIndices = remaining.indices.filter { cues.containsKey(remaining[it].id) }
        val firstIdx = if (seedIndices.isNotEmpty()) seedIndices.random(random) else random.nextInt(remaining.size)
        val ordered = ArrayList<Track>(tracks.size)
        var current = removeAtFast(firstIdx)
        ordered += current
        placed(current)
        val bestIndices = IntArray(4)
        val bestScores = DoubleArray(4)
        while (remaining.isNotEmpty()) {
            val currentCue = cues[current.id]
            if (currentCue == null || remaining.size == 1) {
                var idx = random.nextInt(remaining.size)
                var tries = 1
                while (tries < 8 && spacing(remaining[idx]) > 0.0) { idx = random.nextInt(remaining.size); tries++ }
                current = removeAtFast(idx)
                ordered += current
                placed(current)
                continue
            }
            val count = minOf(remaining.size, 96)
            var poolSize = 0
            for (s in 0 until count) {
                val idx = if (remaining.size <= 96) s else random.nextInt(remaining.size)
                val score = compatibility(currentCue, cues[remaining[idx].id]) - spacing(remaining[idx])
                if (poolSize < 4) {
                    var pos = poolSize
                    while (pos > 0 && score > bestScores[pos - 1]) { bestScores[pos] = bestScores[pos - 1]; bestIndices[pos] = bestIndices[pos - 1]; pos-- }
                    bestScores[pos] = score; bestIndices[pos] = idx; poolSize++
                } else if (score > bestScores[3]) {
                    var pos = 3
                    while (pos > 0 && score > bestScores[pos - 1]) { bestScores[pos] = bestScores[pos - 1]; bestIndices[pos] = bestIndices[pos - 1]; pos-- }
                    bestScores[pos] = score; bestIndices[pos] = idx
                }
            }
            val chosenIdx = bestIndices[random.nextInt(poolSize)]
            current = removeAtFast(chosenIdx)
            ordered += current
            placed(current)
        }
        return ordered
    }
}
