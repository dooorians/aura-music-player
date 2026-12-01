package com.ikko.aura.player.beat

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class LiveAudioSpectrumTest {

    private fun pcm16Sine(freqHz: Double, amplitude: Double, frames: Int = 2048, sampleRate: Int = 44100): ByteBuffer {
        val buf = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (n in 0 until frames) {
            val sample = (amplitude * sin(2.0 * PI * freqHz * n / sampleRate) * 32767.0).toInt().coerceIn(-32768, 32767)
            buf.putShort(sample.toShort())
        }
        buf.flip()
        return buf
    }

    @Test
    fun `bass mid and treble tones drive their respective bars`() {
        val spectrum = LiveAudioSpectrum()
        spectrum.configure(44100, 1, C.ENCODING_PCM_16BIT)
        val out = FloatArray(LiveAudioSpectrum.BAND_COUNT)

        // 85 Hz bass -> band 0 highest, treble band 4 = 0 (dot)
        spectrum.onBuffer(pcm16Sine(85.0, 0.7), 0L)
        spectrum.noteAudible(0.03, 10.0)
        assertTrue(spectrum.readAt(10.0, out))
        assertTrue("Expected band 0 > 0.5, got ${out.contentToString()}", out[0] > 0.5f)
        assertEquals(0f, out[4], 0.01f)

        // 680 Hz mid -> band 2 highest
        spectrum.flush()
        spectrum.onBuffer(pcm16Sine(680.0, 0.7), 0L)
        spectrum.noteAudible(0.03, 20.0)
        assertTrue(spectrum.readAt(20.0, out))
        assertTrue("Expected band 2 > 0.5, got ${out.contentToString()}", out[2] > 0.5f)
        assertTrue("Expected band 2 to dominate bass/treble: ${out.contentToString()}", out[2] > out[0] && out[2] > out[4])

        // 5200 Hz treble -> band 4 highest, bass band 0 = 0 (dot)
        spectrum.flush()
        spectrum.onBuffer(pcm16Sine(5200.0, 0.7), 0L)
        spectrum.noteAudible(0.03, 30.0)
        assertTrue(spectrum.readAt(30.0, out))
        assertTrue("Expected band 4 > 0.5, got ${out.contentToString()}", out[4] > 0.5f)
        assertEquals(0f, out[0], 0.01f)
    }

    @Test
    fun `silence collapses all five bars cleanly to zero`() {
        val spectrum = LiveAudioSpectrum()
        spectrum.configure(44100, 1, C.ENCODING_PCM_16BIT)
        val silence = ByteBuffer.allocate(2048 * 2).order(ByteOrder.LITTLE_ENDIAN)
        spectrum.onBuffer(silence, 0L)
        spectrum.noteAudible(0.03, 5.0)

        val out = FloatArray(LiveAudioSpectrum.BAND_COUNT) { 0.8f }
        assertTrue(spectrum.readAt(5.0, out))
        for (i in out.indices) {
            assertEquals("Expected band $i to be 0 on silence", 0f, out[i], 0.0001f)
        }
    }

    @Test
    fun `pause and stale audible clock immediately return false and zero bands`() {
        val spectrum = LiveAudioSpectrum()
        spectrum.configure(44100, 1, C.ENCODING_PCM_16BIT)
        spectrum.onBuffer(pcm16Sine(230.0, 0.8), 0L)
        spectrum.noteAudible(0.03, 100.0)

        val out = FloatArray(LiveAudioSpectrum.BAND_COUNT)
        assertTrue(spectrum.readAt(100.0, out))
        assertTrue(out[1] > 0.4f)

        // Brief ExoPlayer AudioTrack drain pause (< 0.65s) stays active without dropping to dots
        assertTrue(spectrum.readAt(100.35, out))
        assertTrue(out[1] > 0.4f)

        // Stale wall clock (> 0.65s without audio sink progress) -> inactive & zeroed
        assertFalse(spectrum.readAt(100.8, out))
        assertTrue(out.all { it == 0f })

        // Explicit pause -> immediately inactive & zeroed
        spectrum.noteAudible(0.03, 101.0)
        assertTrue(spectrum.readAt(101.0, out))
        spectrum.onPaused()
        assertFalse(spectrum.readAt(101.0, out))
        assertTrue(out.all { it == 0f })
    }

    @Test
    fun `mid-track activation with buffered audio lead and initial startup still animate immediately`() {
        val spectrum = LiveAudioSpectrum()
        spectrum.configure(44100, 1, C.ENCODING_PCM_16BIT)
        val out = FloatArray(LiveAudioSpectrum.BAND_COUNT)

        // Fresh track start: PCM arrived before AudioTrack reported its first audible timestamp
        spectrum.onBuffer(pcm16Sine(230.0, 0.8), 0L, wallSeconds = 50.0)
        assertTrue(spectrum.readAt(50.05, out))
        assertTrue("Expected immediate startup band 1 > 0.4, got ${out.contentToString()}", out[1] > 0.4f)

        // Mid-track activation: AudioTrack holds 0.85s ahead of audible clock
        spectrum.flush()
        spectrum.onBuffer(pcm16Sine(680.0, 0.8), 10_850_000L, wallSeconds = 60.0)
        spectrum.noteAudible(10.0, 60.0)
        assertTrue(spectrum.readAt(60.02, out))
        assertTrue("Expected immediate mid-track band 2 > 0.4, got ${out.contentToString()}", out[2] > 0.4f)
    }
}
