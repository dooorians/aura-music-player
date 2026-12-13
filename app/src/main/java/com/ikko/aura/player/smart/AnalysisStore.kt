/*
 * Ported from BitChord (github.com/kushagrasinghx/BitChord), package
 * com.music.bitchord.playback.smart — its "Automix" engine. The analysis, the
 * transition planning and the mix itself are theirs, unchanged in substance;
 * what differs is the seam: BitChord analyses YouTube renditions out of its own
 * stream cache, Aura only ever has local files, and the settings object the
 * engine reads is Aura's own.
 */
package com.ikko.aura.player.smart

import android.content.Context
import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Analysis results kept on disk, so a track is measured once and stays measured.
 *
 * ## Why this exists
 *
 * Analysis was in memory only, which meant every app start threw away
 * everything and every track had to earn its result again — from audio that may
 * no longer be on disk to earn it from. Two things conspire against re-earning
 * it:
 *
 *  - The analyzer needs a track's opening, contiguously, and the cache evicts
 *    openings first because they are read once and never touched again. See
 *    [com.ikko.aura.player.DynamicLruCacheEvictor], which now holds them
 *    back — but only within a budget, and only for tracks played recently.
 *  - Even with the bytes present, analysis costs a decode plus two model
 *    inferences, several seconds, and it has to finish *before* the transition
 *    that wants it. Losing that work to a restart means the next few
 *    transitions after every launch are plain crossfades.
 *
 * Neither applies to a result already computed. The audio is a means to the
 * numbers, and the numbers are small.
 *
 * ## Shape
 *
 * One file per track, named by cache key rather than written into a single
 * index, so a write cannot corrupt anything but its own entry and a prune is a
 * file delete. Coordinates are seconds on the track's own timeline, which are
 * identical across renditions of the same recording — the whole reason an
 * analysis is worth keeping in the first place.
 *
 * Only fields the planner reads are stored, and the curves are rounded to
 * milliseconds: they are the bulk of the payload and nothing downstream can
 * tell the difference.
 */
class AnalysisStore(private val context: Context) {

    /**
     * Resolved on first use, not at construction. [TrackAnalyzer] is a field
     * initializer on the playback service, which runs before the service has a
     * base context attached — asking for [Context.getFilesDir] there returns
     * null and takes the whole process down before it can start.
     */
    private val directory by lazy { File(context.filesDir, DIRECTORY) }

    /**
     * Track ids known to have no file, so a track analysed in neither this
     * session nor a previous one does not hit the filesystem on every tick.
     * Only ever grows within a session, and a write clears the entry.
     */
    private val known = ConcurrentHashMap<String, Boolean>()
    private val cache = ConcurrentHashMap<String, TrackAnalysis>()
    private val existingFiles: MutableSet<String> by lazy {
        ConcurrentHashMap.newKeySet<String>().apply { directory.list()?.let(::addAll) }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Reads [trackId]'s stored analysis, or null when there isn't one. */
    fun load(trackId: String): TrackAnalysis? {
        if (trackId.isBlank()) return null
        cache[trackId]?.let { return it }
        if (known[trackId] == false) return null
        val binName = fileNameFor(trackId)
        val jsonName = jsonNameFor(trackId)
        val fileName = when {
            binName in existingFiles -> binName
            jsonName in existingFiles -> jsonName
            else -> {
                known[trackId] = false
                return null
            }
        }
        val file = File(directory, fileName)
        if (!file.exists()) {
            existingFiles.remove(fileName)
            known[trackId] = false
            return null
        }
        return runCatching {
            val stored = if (fileName == binName) {
                StoredBinary.read(file.readBytes())
            } else {
                // Written by a build that stored text: read once more as text, then kept as binary (the same numbers,
                // bit for bit), so the next launch reads it without parsing.
                json.decodeFromString(Stored.serializer(), file.readText())
            }
            // An entry from an older build may hold numbers computed a different
            // way, and a wrong beat grid is worse than none — so it is dropped
            // and re-earned rather than migrated.
            require(stored.version == SCHEMA_VERSION) { "schema ${stored.version}" }
            if (fileName == jsonName) {
                write(binName, stored)
                if (binName in existingFiles) {
                    file.delete()
                    existingFiles.remove(jsonName)
                }
            }
            stored.toAnalysis(trackId)
        }
            .onSuccess {
                cache[trackId] = it
                known[trackId] = true
            }
            .onFailure {
                // A half-written or outdated file is worth exactly nothing and
                // costs a re-analysis to replace, so it goes rather than being
                // returned as a partly-filled result.
                Log.w(TAG, "Discarding unreadable analysis for $trackId", it)
                file.delete()
                existingFiles.remove(fileName)
                cache.remove(trackId)
                known[trackId] = false
            }
            .getOrNull()
    }

    /**
     * Stores [analysis]. Silently does nothing for a result with no usable
     * tempo: a failure is cheap to rediscover and worth rediscovering, since
     * the reason for it is usually missing bytes rather than the track itself.
     */
    fun save(trackId: String, analysis: TrackAnalysis) {
        if (trackId.isBlank() || !analysis.isUsable) return
        runCatching {
            directory.mkdirs()
            write(fileNameFor(trackId), Stored.of(analysis))
            if (File(directory, jsonNameFor(trackId)).delete()) existingFiles.remove(jsonNameFor(trackId))
            cache[trackId] = analysis
            known[trackId] = true
        }.onFailure { Log.w(TAG, "Could not store analysis for $trackId", it) }
        prune()
    }

    private fun write(fileName: String, stored: Stored) {
        val file = File(directory, fileName)
        // Written aside and renamed, so a kill mid-write leaves the old
        // entry rather than a truncated one.
        val temporary = File(directory, file.name + ".tmp")
        temporary.writeBytes(StoredBinary.write(stored))
        if (!temporary.renameTo(file)) temporary.delete() else existingFiles.add(fileName)
    }

    /**
     * Keeps the directory under [MAX_ENTRIES], oldest first.
     *
     * Cheap because it only lists when the count is plausibly over — a
     * directory listing per save would otherwise be a filesystem walk on every
     * analysis.
     */
    private fun prune() {
        if (existingFiles.size <= MAX_ENTRIES) return
        val files = directory.listFiles() ?: return
        if (files.size <= MAX_ENTRIES) return
        files.map { it to it.lastModified() }.sortedBy { it.second }.map { it.first }
            .take(files.size - MAX_ENTRIES)
            .forEach {
                existingFiles.remove(it.name)
                it.delete()
            }
    }

    /** Hashed rather than used raw: a track id is not guaranteed to be a legal filename. */
    private fun fileNameFor(trackId: String): String = "${trackId.hashCode().toUInt()}_${trackId.length}.bin"

    /** The name the same entry had when it was stored as text (JSON), before the binary form. */
    private fun jsonNameFor(trackId: String): String = "${trackId.hashCode().toUInt()}_${trackId.length}.json"

    /**
     * The persisted subset, kept separate from [TrackAnalysis] so that adding a
     * field to the in-memory type is not silently a schema change.
     *
     * [version] is checked on read through [ignoreUnknownKeys] plus an explicit
     * comparison: an entry written by an older build may hold numbers computed a
     * different way, and a wrong beat grid is worse than no beat grid.
     */
    @Serializable
    internal data class Stored(
        val version: Int = SCHEMA_VERSION,
        val duration: Double = 0.0,
        val bpm: Double = 0.0,
        val beatInterval: Double = 0.0,
        val beatConfidence: Double = 0.0,
        val firstBeat: Double = 0.0,
        val downbeats: List<Double> = emptyList(),
        val phraseBoundaries: List<Double> = emptyList(),
        val key: String = "",
        val keyConfidence: Double = 0.0,
        val audibleStartTime: Double? = null,
        val pickupTime: Double? = null,
        val introEndTime: Double = 0.0,
        val outroStartTime: Double = 0.0,
        val contentEndTime: Double = 0.0,
        val mixInTime: Double = 0.0,
        val mixOutTime: Double = 0.0,
        val mixInCandidates: List<StoredCue> = emptyList(),
        val mixOutCandidates: List<StoredCue> = emptyList(),
        val energyCurve: List<StoredEnergy> = emptyList(),
        val lowEnergyCurve: List<StoredEnergy> = emptyList(),
        val vocalActivityMask: List<Double> = emptyList(),
        val vocalProbability: Double = 0.0,
    ) {
        fun toAnalysis(trackId: String) = TrackAnalysis(
            status = TrackAnalysis.STATUS_READY,
            trackId = trackId,
            duration = duration,
            bpm = bpm,
            beatInterval = beatInterval,
            beatConfidence = beatConfidence,
            firstBeat = firstBeat,
            downbeats = downbeats,
            phraseBoundaries = phraseBoundaries,
            key = key,
            keyConfidence = keyConfidence,
            audibleStartTime = audibleStartTime,
            pickupTime = pickupTime,
            introEndTime = introEndTime,
            outroStartTime = outroStartTime,
            contentEndTime = contentEndTime,
            mixInTime = mixInTime,
            mixOutTime = mixOutTime,
            mixInCandidates = mixInCandidates.map { it.toCue() },
            mixOutCandidates = mixOutCandidates.map { it.toCue() },
            energyCurve = energyCurve.map { it.toSample() },
            lowEnergyCurve = lowEnergyCurve.map { it.toSample() },
            vocalActivityMask = vocalActivityMask,
            vocalProbability = vocalProbability,
        )

        companion object {
            fun of(analysis: TrackAnalysis) = Stored(
                duration = analysis.duration,
                bpm = analysis.bpm,
                beatInterval = analysis.beatInterval,
                beatConfidence = analysis.beatConfidence,
                firstBeat = analysis.firstBeat,
                downbeats = analysis.downbeats.map(::round),
                phraseBoundaries = analysis.phraseBoundaries.map(::round),
                key = analysis.key,
                keyConfidence = analysis.keyConfidence,
                audibleStartTime = analysis.audibleStartTime,
                pickupTime = analysis.pickupTime,
                introEndTime = analysis.introEndTime,
                outroStartTime = analysis.outroStartTime,
                contentEndTime = analysis.contentEndTime,
                mixInTime = analysis.mixInTime,
                mixOutTime = analysis.mixOutTime,
                mixInCandidates = analysis.mixInCandidates.map(StoredCue::of),
                mixOutCandidates = analysis.mixOutCandidates.map(StoredCue::of),
                energyCurve = analysis.energyCurve.map(StoredEnergy::of),
                lowEnergyCurve = analysis.lowEnergyCurve.map(StoredEnergy::of),
                vocalActivityMask = analysis.vocalActivityMask.map(::round),
                vocalProbability = analysis.vocalProbability,
            )
        }
    }

    /**
     * [Stored] as raw numbers: the same doubles the text held, read without parsing (the 1,500 entries of a library were
     * 23 MB of JSON decoded at every launch, ~2.8 s of processor).
     */
    internal object StoredBinary {
        private const val MAGIC = 0x41414E31 // "AAN1"

        fun write(s: Stored): ByteArray {
            val bytes = java.io.ByteArrayOutputStream(4096)
            java.io.DataOutputStream(bytes).run {
                writeInt(MAGIC); writeInt(s.version)
                for (v in doubleArrayOf(s.duration, s.bpm, s.beatInterval, s.beatConfidence, s.firstBeat)) writeDouble(v)
                doubles(s.downbeats); doubles(s.phraseBoundaries)
                writeUTF(s.key); writeDouble(s.keyConfidence)
                nullable(s.audibleStartTime); nullable(s.pickupTime)
                for (v in doubleArrayOf(s.introEndTime, s.outroStartTime, s.contentEndTime, s.mixInTime, s.mixOutTime)) writeDouble(v)
                cues(s.mixInCandidates); cues(s.mixOutCandidates)
                energies(s.energyCurve); energies(s.lowEnergyCurve)
                doubles(s.vocalActivityMask); writeDouble(s.vocalProbability)
                flush()
            }
            return bytes.toByteArray()
        }

        fun read(data: ByteArray): Stored {
            val b = java.io.DataInputStream(java.io.ByteArrayInputStream(data))
            require(b.readInt() == MAGIC) { "not an analysis" }
            val version = b.readInt()
            val duration = b.readDouble(); val bpm = b.readDouble(); val beatInterval = b.readDouble()
            val beatConfidence = b.readDouble(); val firstBeat = b.readDouble()
            val downbeats = b.doubles(); val phraseBoundaries = b.doubles()
            val key = b.readUTF(); val keyConfidence = b.readDouble()
            val audibleStartTime = b.nullable(); val pickupTime = b.nullable()
            val introEndTime = b.readDouble(); val outroStartTime = b.readDouble(); val contentEndTime = b.readDouble()
            val mixInTime = b.readDouble(); val mixOutTime = b.readDouble()
            val mixIn = b.cues(); val mixOut = b.cues()
            val energy = b.energies(); val lowEnergy = b.energies()
            val vocal = b.doubles(); val vocalProbability = b.readDouble()
            require(b.available() == 0) { "trailing bytes" }
            return Stored(
                version, duration, bpm, beatInterval, beatConfidence, firstBeat, downbeats, phraseBoundaries, key, keyConfidence,
                audibleStartTime, pickupTime, introEndTime, outroStartTime, contentEndTime, mixInTime, mixOutTime,
                mixIn, mixOut, energy, lowEnergy, vocal, vocalProbability,
            )
        }

        private fun java.io.DataOutputStream.doubles(list: List<Double>) { writeInt(list.size); list.forEach(::writeDouble) }
        private fun java.io.DataOutputStream.nullable(v: Double?) { writeBoolean(v != null); if (v != null) writeDouble(v) }
        private fun java.io.DataOutputStream.cues(list: List<StoredCue>) {
            writeInt(list.size); list.forEach { writeDouble(it.time); writeDouble(it.score); writeUTF(it.type) }
        }
        private fun java.io.DataOutputStream.energies(list: List<StoredEnergy>) {
            writeInt(list.size); list.forEach { writeDouble(it.time); writeDouble(it.energy) }
        }

        private fun java.io.DataInputStream.doubles(): List<Double> = List(readInt()) { readDouble() }
        private fun java.io.DataInputStream.nullable(): Double? = if (readBoolean()) readDouble() else null
        private fun java.io.DataInputStream.cues(): List<StoredCue> = List(readInt()) { StoredCue(readDouble(), readDouble(), readUTF()) }
        private fun java.io.DataInputStream.energies(): List<StoredEnergy> = List(readInt()) { StoredEnergy(readDouble(), readDouble()) }
    }

    @Serializable
    internal data class StoredCue(val time: Double, val score: Double, val type: String) {
        fun toCue() = MixCandidate(time = time, score = score, type = type)

        companion object {
            fun of(cue: MixCandidate) = StoredCue(round(cue.time), round(cue.score), cue.type)
        }
    }

    @Serializable
    internal data class StoredEnergy(val time: Double, val energy: Double) {
        fun toSample() = EnergySample(time = time, energy = energy)

        companion object {
            fun of(sample: EnergySample) = StoredEnergy(round(sample.time), round(sample.energy))
        }
    }

    private companion object {
        const val TAG = "AuraAnalysisStore"
        const val DIRECTORY = "smart_analysis"

        /**
         * Bump whenever a stored number starts being computed differently.
         * Entries from an older schema are ignored rather than migrated: a
         * re-analysis costs seconds, and a beat grid interpreted under the wrong
         * assumptions is silently wrong for the life of the file.
         */
        const val SCHEMA_VERSION = 1

        /** A few thousand tracks' worth, at tens of kilobytes each. */
        const val MAX_ENTRIES = 2_000

        /** Milliseconds is finer than anything downstream distinguishes. */
        fun round(value: Double): Double =
            if (value.isFinite()) Math.round(value * 1000.0) / 1000.0 else 0.0
    }
}
