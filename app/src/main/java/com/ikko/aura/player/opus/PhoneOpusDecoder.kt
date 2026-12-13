package com.ikko.aura.player.opus

import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.Decoder
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import java.util.concurrent.Executor

/**
 * Opus decoded in the app's process with the phone's libopus, step for step as C2SoftOpusDec does it, so the
 * samples are the system decoder's: same library, same 16-bit call, same gain, same samples dropped at the front.
 * What changes is only where it runs: no round trip to media.swcodec for each 20 ms packet.
 *
 * One more thing is copied from the stock path: when the next song of the same player has the same set-up data, the
 * system keeps its codec and flushes it between the two songs ([flushBeforeNextInput]), which drops the seek
 * pre-roll, not the codec delay, at the start of the new song.
 */
@UnstableApi
internal class PhoneOpusDecoder(private val setup: OpusSetup) :
    Decoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, DecoderException> {

    val channels get() = setup.channels

    private val engine = Engine(setup)
    @Volatile private var flushPending = false

    /** The next packet queued starts a new song: the decoder is flushed just before it. */
    fun flushBeforeNextInput() { flushPending = true }

    override fun getName() = NAME
    override fun setOutputStartTimeUs(outputStartTimeUs: Long) = engine.setOutputStartTimeUs(outputStartTimeUs)
    override fun dequeueInputBuffer(): DecoderInputBuffer? = engine.dequeueInputBuffer()

    override fun queueInputBuffer(inputBuffer: DecoderInputBuffer) {
        if (flushPending) {
            flushPending = false
            engine.flushBefore = inputBuffer
        }
        engine.queueInputBuffer(inputBuffer)
    }

    override fun dequeueOutputBuffer(): SimpleDecoderOutputBuffer? = engine.dequeueOutputBuffer()

    override fun flush() {
        flushPending = false
        engine.flushBefore = null
        engine.flush()
    }

    override fun release() = engine.release()

    override fun setCallback(callback: Decoder.Callback, executor: Executor) = engine.setCallback(callback, executor)

    private class Engine(private val setup: OpusSetup) :
        SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, DecoderException>(
            // SimpleDecoder fills both arrays itself, through createInputBuffer and createOutputBuffer.
            @Suppress("UNCHECKED_CAST") (arrayOfNulls<DecoderInputBuffer>(BUFFERS) as Array<DecoderInputBuffer>),
            @Suppress("UNCHECKED_CAST") (arrayOfNulls<SimpleDecoderOutputBuffer>(BUFFERS) as Array<SimpleDecoderOutputBuffer>),
        ) {

        private val handle = OpusNative.nativeCreate(setup.channels, setup.gainQ8)
        private val trim = OpusFrontTrim(setup.codecDelay, setup.seekPreRoll)
        @Volatile var flushBefore: DecoderInputBuffer? = null

        init {
            if (handle == 0L) throw DecoderException("libopus: le décodeur n'a pas pu être créé")
            setInitialInputBufferSize(MAX_FRAMES)
        }

        override fun getName() = NAME

        override fun createInputBuffer() = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

        override fun createOutputBuffer() = SimpleDecoderOutputBuffer { releaseOutputBuffer(it) }

        override fun createUnexpectedDecodeException(error: Throwable) = DecoderException("libopus: erreur inattendue", error)

        override fun decode(inputBuffer: DecoderInputBuffer, outputBuffer: SimpleDecoderOutputBuffer, reset: Boolean): DecoderException? {
            val newSong = inputBuffer === flushBefore
            if (newSong) flushBefore = null
            if (reset || newSong) {
                OpusNative.nativeReset(handle)
                trim.onFlush()
            }
            val input = inputBuffer.data ?: return null
            trim.beforeDecode(inputBuffer.timeUs)
            val frameBytes = 2 * setup.channels
            val out = outputBuffer.init(inputBuffer.timeUs, MAX_FRAMES * frameBytes)
            val frames = OpusNative.nativeDecode(handle, input, input.position(), input.remaining(), out)
            if (frames < 0) return DecoderException("libopus: erreur de décodage $frames")
            val kept = trim.keep(frames)
            if (kept == 0) {
                outputBuffer.shouldBeSkipped = true
                return null
            }
            out.position(trim.offsetFrames * frameBytes)
            out.limit((trim.offsetFrames + kept) * frameBytes)
            return null
        }

        override fun release() {
            super.release()
            OpusNative.nativeRelease(handle)
        }
    }

    companion object {
        const val NAME = "aura-libopus"
        private const val BUFFERS = 16
        /** kMaxOpusOutputPacketSizeSamples: 120 ms at 48 kHz. */
        private const val MAX_FRAMES = 960 * 6
    }
}
