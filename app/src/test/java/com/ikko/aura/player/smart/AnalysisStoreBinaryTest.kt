package com.ikko.aura.player.smart

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AnalysisStoreBinaryTest {
    private val sample = AnalysisStore.Stored(
        version = 1, duration = 213.457, bpm = 121.98765, beatInterval = 0.4918, beatConfidence = 0.83, firstBeat = 0.112,
        downbeats = listOf(0.112, 2.079, 4.046), phraseBoundaries = listOf(15.9, 31.6), key = "C#m", keyConfidence = 0.61,
        audibleStartTime = 0.03, pickupTime = null, introEndTime = 16.0, outroStartTime = 190.2, contentEndTime = 210.1,
        mixInTime = 0.112, mixOutTime = 195.3,
        mixInCandidates = listOf(AnalysisStore.StoredCue(0.112, 0.9, "phrase")),
        mixOutCandidates = listOf(AnalysisStore.StoredCue(195.3, 0.7, "outro"), AnalysisStore.StoredCue(180.0, 0.4, "drop")),
        energyCurve = List(500) { AnalysisStore.StoredEnergy(it * 0.427, Math.round(Math.sin(it * 0.1) * 1e6) / 1e6) },
        lowEnergyCurve = listOf(AnalysisStore.StoredEnergy(0.0, 1e-9)),
        vocalActivityMask = listOf(0.0, 0.25, 1.0), vocalProbability = 0.33,
    )

    @Test fun binaryKeepsEveryNumber() {
        assertEquals(sample, AnalysisStore.StoredBinary.read(AnalysisStore.StoredBinary.write(sample)))
    }

    @Test fun anEntryReadFromTextIsTheSameReadFromBinary() {
        // La conversion à la première lecture : le texte relu donne exactement ce que donne le binaire écrit depuis lui.
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val fromText = json.decodeFromString(AnalysisStore.Stored.serializer(), json.encodeToString(AnalysisStore.Stored.serializer(), sample))
        assertEquals(fromText, AnalysisStore.StoredBinary.read(AnalysisStore.StoredBinary.write(fromText)))
        assertEquals(sample, fromText)
    }

    @Test fun aTruncatedFileIsRefused() {
        val bytes = AnalysisStore.StoredBinary.write(sample)
        assertThrows(Exception::class.java) { AnalysisStore.StoredBinary.read(bytes.copyOf(bytes.size - 3)) }
        assertThrows(Exception::class.java) { AnalysisStore.StoredBinary.read("{\"version\":1}".toByteArray()) }
    }
}
