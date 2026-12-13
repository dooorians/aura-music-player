package com.ikko.aura.player.opus

import java.nio.ByteBuffer

/** The phone's own libopus, called from the app's process (cpp/jni/opus_jni.cpp). */
internal object OpusNative {
    val available: Boolean = runCatching { System.loadLibrary("aura_opus") }.isSuccess

    @JvmStatic external fun nativeCreate(channels: Int, gainQ8: Int): Long

    /** Decodes one packet into [out] as 16-bit interleaved PCM; the frames per channel, or a negative error. */
    @JvmStatic external fun nativeDecode(handle: Long, input: ByteBuffer, offset: Int, size: Int, out: ByteBuffer): Int

    @JvmStatic external fun nativeReset(handle: Long)

    @JvmStatic external fun nativeRelease(handle: Long)
}
