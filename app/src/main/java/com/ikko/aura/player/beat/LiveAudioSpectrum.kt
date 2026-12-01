package com.ikko.aura.player.beat

import androidx.media3.common.C
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Real-time 5-band audio spectrum tap for the Queue screen's "EN LECTURE" waveform indicator.
 *
 * Sits directly on [BeatAudioSink] so it hears every decoded PCM stream (local files, YouTube Music,
 * JioSaavn, Bluetooth, USB DAC) with zero `RECORD_AUDIO` permission and zero per-buffer heap allocations.
 *
 * Five logarithmically spaced Goertzel filters (bass -> treble) run over Hann-windowed 512-sample hops
 * (~86 Hz at 44.1 kHz) and are timestamped in the audio sink's own presentation clock so the UI reads the
 * exact spectrum reaching the listener's ears (compensating for ExoPlayer / Bluetooth output buffering).
 * True silence or paused playback cleanly gates every band to `0f` so the UI morphs fluidly into 5 dots.
 */
class LiveAudioSpectrum {

    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_INVALID

    // Precomputed Hann window and per-band Goertzel coefficients (2 * cos(2 * pi * f / sr)).
    private val hann = FloatArray(WINDOW_SIZE) { n ->
        (0.5 * (1.0 - cos(2.0 * PI * n / (WINDOW_SIZE - 1)))).toFloat()
    }
    private val goertzelCoeff = FloatArray(BAND_COUNT)

    // Accumulation buffer on the playback thread (single writer).
    private val window = FloatArray(WINDOW_SIZE)
    private var filled = 0
    private var hopStartSeconds = 0.0
    private var adaptivePeak = MIN_PEAK_REF

    // Lock-free timestamped ring buffer written by the playback thread, read by the UI thread.
    private val ringTimes = DoubleArray(RING_SIZE)
    private val ringBands = FloatArray(RING_SIZE * BAND_COUNT)
    @Volatile private var ringWritten = 0

    // Audible clock anchor reported by the real AudioSink (output latency included).
    @Volatile private var audibleSeconds = Double.NaN
    @Volatile private var audibleWallSeconds = 0.0
    @Volatile private var lastBufferWallSeconds = Double.NaN
    @Volatile private var paused = false

    fun configure(sampleRate: Int, channels: Int, encoding: Int) {
        if (sampleRate == this.sampleRate && channels == this.channels && encoding == this.encoding) return
        this.sampleRate = sampleRate
        this.channels = channels
        this.encoding = encoding
        if (sampleRate > 0) {
            val nyquist = sampleRate * 0.48f
            for (b in 0 until BAND_COUNT) {
                val freq = BAND_FREQS_HZ[b].coerceAtMost(nyquist)
                val omega = 2.0 * PI * freq / sampleRate
                goertzelCoeff[b] = (2.0 * cos(omega)).toFloat()
            }
        }
        flush()
    }

    fun flush() {
        filled = 0
        adaptivePeak = MIN_PEAK_REF
        audibleSeconds = Double.NaN
        lastBufferWallSeconds = Double.NaN
        ringWritten = 0
    }

    fun onPaused() {
        paused = true
        audibleSeconds = Double.NaN
        lastBufferWallSeconds = Double.NaN
    }

    fun noteAudible(seconds: Double, wallSeconds: Double) {
        paused = false
        audibleSeconds = seconds
        audibleWallSeconds = wallSeconds
    }

    /** Reads decoded PCM samples from [buffer] without modifying its position or limit. */
    fun onBuffer(buffer: ByteBuffer, presentationUs: Long, wallSeconds: Double = Double.NaN) {
        if (sampleRate <= 0 || channels <= 0) return
        paused = false
        if (!wallSeconds.isNaN()) lastBufferWallSeconds = wallSeconds
        val bytes = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_FLOAT -> 4
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT -> 4
            else -> return
        }
        val view = buffer.duplicate().order(buffer.order())
        val frameBytes = bytes * channels
        val frames = view.remaining() / frameBytes
        if (frames <= 0) return

        val start = view.position()
        val baseSeconds = presentationUs / 1_000_000.0
        var idx = filled

        for (f in 0 until frames) {
            if (idx == 0) hopStartSeconds = baseSeconds + f.toDouble() / sampleRate
            val at = start + f * frameBytes
            var x = sampleAt(view, at)
            if (channels > 1) x = (x + sampleAt(view, at + bytes)) * 0.5f
            window[idx++] = x
            if (idx >= WINDOW_SIZE) {
                analyzeWindow(hopStartSeconds + (WINDOW_SIZE * 0.5) / sampleRate)
                idx = 0
            }
        }
        filled = idx
    }

    private fun sampleAt(b: ByteBuffer, index: Int): Float = when (encoding) {
        C.ENCODING_PCM_16BIT -> b.getShort(index) / 32768f
        C.ENCODING_PCM_FLOAT -> b.getFloat(index)
        C.ENCODING_PCM_24BIT -> {
            val v = (b.get(index).toInt() and 0xFF) or
                ((b.get(index + 1).toInt() and 0xFF) shl 8) or
                (b.get(index + 2).toInt() shl 16)
            v / 8388608f
        }
        else -> b.getInt(index) / 2147483648f
    }

    private fun analyzeWindow(centerSeconds: Double) {
        var sumSq = 0.0
        for (i in 0 until WINDOW_SIZE) {
            val s = window[i]
            sumSq += (s * s).toDouble()
        }
        val rms = sqrt(sumSq / WINDOW_SIZE).toFloat()

        val slot = ringWritten % RING_SIZE
        val base = slot * BAND_COUNT
        if (rms < SILENCE_RMS) {
            // Decay peak gently during silence without letting noise floor amplify tiny hiss.
            adaptivePeak = max(MIN_PEAK_REF, adaptivePeak * 0.996f)
            for (b in 0 until BAND_COUNT) ringBands[base + b] = 0f
            ringTimes[slot] = centerSeconds
            ringWritten = ringWritten + 1
            return
        }

        // Compute the 5 Hann-windowed Goertzel magnitudes.
        var maxWeighted = 0f
        var b0 = 0f; var b1 = 0f; var b2 = 0f; var b3 = 0f; var b4 = 0f
        for (b in 0 until BAND_COUNT) {
            val coeff = goertzelCoeff[b]
            var q1 = 0f
            var q2 = 0f
            for (i in 0 until WINDOW_SIZE) {
                val q0 = coeff * q1 - q2 + window[i] * hann[i]
                q2 = q1
                q1 = q0
            }
            val power = (q1 * q1 + q2 * q2 - coeff * q1 * q2).coerceAtLeast(0f)
            // Normalize by Hann-windowed N/2 (~N/4 coherent gain) and apply perceptual frequency tilt.
            val mag = (sqrt(power) / (WINDOW_SIZE * 0.25f)) * BAND_GAINS[b]
            if (mag > maxWeighted) maxWeighted = mag
            when (b) {
                0 -> b0 = mag
                1 -> b1 = mag
                2 -> b2 = mag
                3 -> b3 = mag
                else -> b4 = mag
            }
        }

        // Smooth adaptive gain control: fast upward adaptation, slow downward release so quiet passages stay gentle.
        adaptivePeak = if (maxWeighted > adaptivePeak) {
            adaptivePeak + (maxWeighted - adaptivePeak) * 0.25f
        } else {
            max(MIN_PEAK_REF, adaptivePeak * 0.992f)
        }
        val invPeak = 1f / adaptivePeak.coerceAtLeast(MIN_PEAK_REF)

        ringBands[base + 0] = shapeLevel(b0 * invPeak)
        ringBands[base + 1] = shapeLevel(b1 * invPeak)
        ringBands[base + 2] = shapeLevel(b2 * invPeak)
        ringBands[base + 3] = shapeLevel(b3 * invPeak)
        ringBands[base + 4] = shapeLevel(b4 * invPeak)
        ringTimes[slot] = centerSeconds
        ringWritten = ringWritten + 1
    }

    private fun shapeLevel(normalized: Float): Float {
        val clamped = normalized.coerceIn(0f, 1.08f) / 1.08f
        val compressed = clamped.pow(0.55f)
        if (compressed <= BAND_NOISE_FLOOR) return 0f
        return ((compressed - BAND_NOISE_FLOOR) / (1f - BAND_NOISE_FLOOR)).coerceIn(0f, 1f)
    }

    /**
     * Writes the 5 band levels (`0f..1f`) matching the audio currently reaching the listener's ears at [wallSeconds]
     * into [out]. Returns `true` if live audio is active, or `false` (and zeros [out]) when paused, stale, or empty.
     */
    fun readAt(wallSeconds: Double, out: FloatArray): Boolean {
        val heard = audibleSeconds
        val written = ringWritten
        val count = min(BAND_COUNT, out.size)
        if (paused || written == 0) {
            for (i in 0 until count) out[i] = 0f
            return false
        }
        // Right after starting a track, AudioTrack can take 100-300 ms before reporting its first
        // audible timestamp while PCM buffers are already flowing; surface the latest decoded frame
        // immediately so the waveform wakes up on tap instead of sitting flat as dots.
        if (heard.isNaN()) {
            val bufWall = lastBufferWallSeconds
            if (!bufWall.isNaN() && wallSeconds - bufWall <= STALE_SECONDS) {
                val latestSlot = (written - 1) % RING_SIZE
                val base = latestSlot * BAND_COUNT
                for (b in 0 until count) out[b] = ringBands[base + b]
                return true
            }
            for (i in 0 until count) out[i] = 0f
            return false
        }
        val freshestWall = if (!lastBufferWallSeconds.isNaN()) max(audibleWallSeconds, lastBufferWallSeconds) else audibleWallSeconds
        if (wallSeconds - freshestWall > STALE_SECONDS) {
            for (i in 0 until count) out[i] = 0f
            return false
        }
        val now = heard + (wallSeconds - audibleWallSeconds).coerceAtLeast(0.0)
        val stop = max(0, written - RING_SIZE)
        var i = written - 1
        while (i >= stop) {
            val slot = i % RING_SIZE
            val t = ringTimes[slot]
            if (t <= now) {
                if (now - t > MAX_FRAME_AGE_SECONDS) break
                val base = slot * BAND_COUNT
                for (b in 0 until count) out[b] = ringBands[base + b]
                return true
            }
            i--
        }
        // When spectrum capture activates mid-track (opening Album / Morceaux / Playlist while
        // audio is already playing), DefaultAudioSink can hold 0.4-1.2 s of PCM buffered ahead of
        // the audible clock; use the earliest buffered frame until `now` catches up.
        val oldestSlot = stop % RING_SIZE
        val oldestTime = ringTimes[oldestSlot]
        if (oldestTime > now && oldestTime - now <= EARLY_LEAD_SECONDS) {
            val base = oldestSlot * BAND_COUNT
            for (b in 0 until count) out[b] = ringBands[base + b]
            return true
        }
        for (b in 0 until count) out[b] = 0f
        return false
    }

    companion object {
        const val BAND_COUNT = 5
        private const val WINDOW_SIZE = 512
        // ~2.7 s of 512-sample hops at 48 kHz so Bluetooth / large AudioTrack buffers never wrap before playback.
        private const val RING_SIZE = 256

        // Five musical frequency centres (left = bass/kick, right = treble/hats).
        private val BAND_FREQS_HZ = floatArrayOf(85f, 230f, 680f, 1900f, 5200f)

        // Pink-spectrum tilt compensation so bass kicks punch hardest while vocals and hats stay lively.
        private val BAND_GAINS = floatArrayOf(1.05f, 1.35f, 1.75f, 2.35f, 3.10f)

        // Hard silence gate (~ -53 dBFS RMS): ensures silence cleanly collapses all 5 bars into dots.
        private const val SILENCE_RMS = 0.0022f

        // Per-band noise floor so quiet individual bands drop cleanly to 0f (individual dots).
        private const val BAND_NOISE_FLOOR = 0.09f

        // Minimum adaptive peak reference so soft background noise is never boosted into fake bars.
        private const val MIN_PEAK_REF = 0.06f

        // Tolerate ExoPlayer's 200-450 ms AudioTrack drain pauses without falsely collapsing bars to dots.
        private const val STALE_SECONDS = 0.65
        private const val MAX_FRAME_AGE_SECONDS = 0.50
        private const val EARLY_LEAD_SECONDS = 2.00
    }
}

/**
 * Reference-counted activation gate for [LiveAudioSpectrum]: only active while a visible UI surface
 * (such as the open Queue screen's "EN LECTURE" card) holds it via [retain].
 */
object LiveSpectrumBridge {
    private val holders = AtomicInteger(0)
    private val _audioActive = MutableStateFlow(false)

    /** True while the audio sink is actively pushing audible PCM frames (false when paused). */
    val audioActive: StateFlow<Boolean> = _audioActive.asStateFlow()

    val wanted: Boolean get() = holders.get() > 0

    fun retain() {
        holders.updateAndGet { (it + 1).coerceAtLeast(1) }
    }

    fun release() {
        holders.updateAndGet { (it - 1).coerceAtLeast(0) }
    }

    fun markAudioActive(active: Boolean) {
        if (_audioActive.value != active) _audioActive.value = active
    }

    fun readBands(out: FloatArray): Boolean {
        val spectrum = BeatGrids.active?.spectrum ?: run {
            for (i in out.indices) out[i] = 0f
            return false
        }
        return spectrum.readAt(android.os.SystemClock.elapsedRealtimeNanos() / 1e9, out)
    }
}
