package com.ikko.aura.core.audio.dsp

import java.nio.ByteBuffer

/**
 * Native C++ / ARM64 NEON acceleration for the real-time audio DSP chain ([DspAudioProcessor],
 * [BiquadCascade], [Limiter], [LoudnessMeter]). Falls back seamlessly to the identical Kotlin
 * implementations in JVM unit tests where `libaura_dsp.so` is not present.
 */
internal object DspNative {
    const val ENC_PCM_16 = 1
    const val ENC_PCM_24 = 2
    const val ENC_PCM_32 = 3
    const val ENC_PCM_FLOAT = 4

    val available: Boolean = runCatching { System.loadLibrary("aura_dsp") }.isSuccess

    @JvmStatic
    external fun nativeDecodePcm(
        inputBuffer: ByteBuffer,
        byteOffset: Int,
        encoding: Int,
        outArray: FloatArray,
        samples: Int,
    ): Boolean

    @JvmStatic
    external fun nativeEncodeFloat(
        srcArray: FloatArray,
        samples: Int,
        dstBuffer: ByteBuffer,
    ): Boolean

    @JvmStatic
    external fun nativeBiquadProcess(
        buffer: FloatArray,
        startFrame: Int,
        frames: Int,
        channels: Int,
        count: Int,
        targetGains: DoubleArray,
        currentGains: DoubleArray,
        coefficients: DoubleArray,
        state: DoubleArray,
    ): Boolean

    @JvmStatic
    external fun nativeLimiterProcess(
        buffer: FloatArray,
        startFrame: Int,
        frames: Int,
        channels: Int,
        release: Double,
        gainInOut: DoubleArray,
    ): Boolean

    @JvmStatic
    external fun nativeLoudnessChunk(
        buffer: FloatArray,
        startFrame: Int,
        frames: Int,
        channels: Int,
        shelf: DoubleArray,
        highPass: DoubleArray,
        shelfState: DoubleArray,
        highPassState: DoubleArray,
        weights: DoubleArray,
    ): Double
}
