package com.ikko.aura.player.opus

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.CryptoConfig
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer

/**
 * Plays Opus through [PhoneOpusDecoder]; placed before the stock renderers, it takes only the Opus streams the system
 * decoder would have decoded with its default layout, and leaves every other format where it was.
 */
@UnstableApi
internal class PhoneOpusRenderer(handler: Handler?, listener: AudioRendererEventListener?, sink: AudioSink) :
    DecoderAudioRenderer<PhoneOpusDecoder>(handler, listener, sink) {

    override fun getName() = "PhoneOpusRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        if (format.sampleMimeType != MimeTypes.AUDIO_OPUS) return C.FORMAT_UNSUPPORTED_TYPE
        val setup = OpusSetup.from(format.initializationData)
        return when {
            !OpusNative.available || setup == null -> C.FORMAT_UNSUPPORTED_SUBTYPE
            !sinkSupportsFormat(Util.getPcmFormat(C.ENCODING_PCM_16BIT, setup.channels, RATE)) -> C.FORMAT_UNSUPPORTED_SUBTYPE
            format.cryptoType != C.CRYPTO_TYPE_NONE -> C.FORMAT_UNSUPPORTED_DRM
            else -> C.FORMAT_HANDLED
        }
    }

    private var current: PhoneOpusDecoder? = null

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?) =
        PhoneOpusDecoder(checkNotNull(OpusSetup.from(format.initializationData))).also { current = it }

    /**
     * As the stock renderer decides for the system codec (MediaCodecInfo.canReuseCodec): a next song with the same
     * channels, rate and set-up data keeps the decoder, flushed between the two songs; any other change makes a new one.
     */
    override fun canReuseDecoder(decoderName: String, oldFormat: Format, newFormat: Format): DecoderReuseEvaluation {
        val decoder = current
        if (decoder == null || !OpusReuse.keepsDecoder(oldFormat, newFormat)) return super.canReuseDecoder(decoderName, oldFormat, newFormat)
        decoder.flushBeforeNextInput()
        return DecoderReuseEvaluation(decoderName, oldFormat, newFormat, DecoderReuseEvaluation.REUSE_RESULT_YES_WITH_FLUSH, 0)
    }

    override fun getOutputFormat(decoder: PhoneOpusDecoder): Format =
        Util.getPcmFormat(C.ENCODING_PCM_16BIT, decoder.channels, RATE)

    private companion object {
        const val RATE = 48000
    }
}
