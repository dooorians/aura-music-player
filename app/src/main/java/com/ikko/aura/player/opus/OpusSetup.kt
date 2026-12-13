package com.ikko.aura.player.opus

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * What the system's Opus decoder (C2SoftOpusDec, AOSP) reads from a stream's set-up data, read the same way:
 * the OpusHead header, then the codec delay and the seek pre-roll, in nanoseconds, turned into samples at 48 kHz.
 * Only the layouts the system decodes with its default mapping are taken (one or two channels, mapping family 0);
 * anything else is left to the system's own decoder, so it sounds as it always did.
 */
internal data class OpusSetup(val channels: Int, val gainQ8: Int, val codecDelay: Long, val seekPreRoll: Long) {
    companion object {
        private const val RATE = 48000

        fun from(initializationData: List<ByteArray>): OpusSetup? {
            val head = initializationData.firstOrNull() ?: return null
            if (head.size < 19 || String(head, 0, 8, Charsets.US_ASCII) != "OpusHead") return null
            val channels = head[9].toInt() and 0xFF
            if (channels !in 1..2 || head[18].toInt() != 0) return null
            val gain = ((head[16].toInt() and 0xFF) or (head[17].toInt() shl 8)).toShort().toInt()
            return OpusSetup(
                channels = channels,
                gainQ8 = gain,
                codecDelay = initializationData.getOrNull(1)?.let(::samplesOf) ?: 0L,
                seekPreRoll = initializationData.getOrNull(2)?.let(::samplesOf) ?: 0L,
            )
        }

        /** C2SoftOpusDec's ns_to_samples: `static_cast<double>(ns) * rate / 1000000000`, cut toward zero. */
        private fun samplesOf(bytes: ByteArray): Long? {
            if (bytes.size != 8) return null
            val ns = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder()).long
            return (ns.toDouble() * RATE / 1_000_000_000).toLong()
        }
    }
}

/**
 * The samples dropped from the front of the decoded audio, as C2SoftOpusDec drops them: the codec delay at the start
 * of a stream (and at time zero), the seek pre-roll after a flush.
 */
internal class OpusFrontTrim(private val codecDelay: Long, private val seekPreRoll: Long) {
    private var toDiscard = codecDelay

    /** Frames skipped at the front of the last decoded packet. */
    var offsetFrames = 0
        private set

    fun onFlush() { toDiscard = seekPreRoll }

    fun beforeDecode(timeUs: Long) { if (timeUs == 0L) toDiscard = codecDelay }

    /** Of [decoded] frames, how many are kept; [offsetFrames] says where they start. */
    fun keep(decoded: Int): Int {
        offsetFrames = 0
        if (toDiscard <= 0) return decoded
        return if (toDiscard > decoded) {
            toDiscard -= decoded
            0
        } else {
            offsetFrames = toDiscard.toInt()
            toDiscard = 0
            decoded - offsetFrames
        }
    }
}

/** MediaCodecInfo.canReuseCodec's audio rule for Opus: same type, channels, rate, encoding and set-up data. */
internal object OpusReuse {
    fun keepsDecoder(old: androidx.media3.common.Format, new: androidx.media3.common.Format): Boolean =
        old.sampleMimeType == new.sampleMimeType &&
            old.channelCount == new.channelCount &&
            old.sampleRate == new.sampleRate &&
            old.pcmEncoding == new.pcmEncoding &&
            old.initializationDataEquals(new)
}
