package com.ikko.aura.player.beat

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import java.nio.ByteBuffer

/**
 * An audio sink that lets a [BeatDetector] hear what passes through it, and changes nothing about it: every call goes on
 * to the real sink as it came.
 */
@UnstableApi
class BeatAudioSink(private val sink: AudioSink, private val detector: BeatDetector) : AudioSink by sink {

    // handleBuffer is called again with the same buffer until the sink has taken all of it: it is heard once.
    private var heard: ByteBuffer? = null
    private var heardAt = Long.MIN_VALUE
    private var wasBeatWanted = false
    private var wasSpectrumWanted = false

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        if (inputFormat.pcmEncoding != Format.NO_VALUE) {
            detector.configure(inputFormat.sampleRate, inputFormat.channelCount, inputFormat.pcmEncoding)
            detector.spectrum.configure(inputFormat.sampleRate, inputFormat.channelCount, inputFormat.pcmEncoding)
        } else {
            detector.configure(0, 0, C.ENCODING_INVALID)
            detector.spectrum.configure(0, 0, C.ENCODING_INVALID)
        }
        sink.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val isActiveDetector = BeatGrids.active === detector
        if (isActiveDetector) LiveSpectrumBridge.markAudioActive(true)
        val wantBeat = BeatGrids.wanted
        val wantSpectrum = LiveSpectrumBridge.wanted
        if (!wantBeat && !wantSpectrum) {
            wasBeatWanted = false
            wasSpectrumWanted = false
            heard = null
            return sink.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }
        if (wantBeat && !wasBeatWanted) {
            wasBeatWanted = true
            detector.flush()
        } else if (!wantBeat) {
            wasBeatWanted = false
        }
        if (wantSpectrum && !wasSpectrumWanted) {
            wasSpectrumWanted = true
            detector.spectrum.flush()
        } else if (!wantSpectrum) {
            wasSpectrumWanted = false
        }
        val wallSec = android.os.SystemClock.elapsedRealtimeNanos() / 1e9
        if (buffer !== heard || presentationTimeUs != heardAt) {
            heard = buffer
            heardAt = presentationTimeUs
            if (wantBeat) detector.onBuffer(buffer, presentationTimeUs)
            if (wantSpectrum) detector.spectrum.onBuffer(buffer, presentationTimeUs, wallSec)
        }
        val taken = sink.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (taken) heard = null
        val audible = sink.getCurrentPositionUs(false)
        if (audible != AudioSink.CURRENT_POSITION_NOT_SET) {
            val audibleSec = audible / 1_000_000.0
            if (wantBeat) detector.noteAudible(audibleSec, wallSec)
            if (wantSpectrum) detector.spectrum.noteAudible(audibleSec, wallSec)
        }
        return taken
    }

    override fun pause() {
        if (BeatGrids.active === detector) LiveSpectrumBridge.markAudioActive(false)
        detector.spectrum.onPaused()
        sink.pause()
    }

    override fun flush() {
        heard = null
        detector.flush()
        detector.spectrum.flush()
        sink.flush()
    }
}
