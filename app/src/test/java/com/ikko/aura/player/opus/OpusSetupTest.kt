package com.ikko.aura.player.opus

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpusSetupTest {
    private fun head(channels: Int = 2, gain: Int = 0, family: Int = 0): ByteArray {
        val b = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
        b.put("OpusHead".toByteArray()).put(1).put(channels.toByte()).putShort(312).putInt(48000).putShort(gain.toShort()).put(family.toByte())
        return b.array()
    }

    private fun ns(value: Long) = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putLong(value).array()

    @Test fun readsTheStreamsOfYouTube() {
        // Ce que donnent les flux Opus de YouTube Music : 6,5 ms de retard, 80 ms de pré-roulage.
        assertEquals(OpusSetup(2, 0, 312, 3840), OpusSetup.from(listOf(head(), ns(6_500_000), ns(80_000_000))))
    }

    @Test fun keepsTheGainSigned() {
        assertEquals(-256, OpusSetup.from(listOf(head(gain = -256)))!!.gainQ8)
    }

    @Test fun withoutDelaysNothingIsDropped() {
        assertEquals(OpusSetup(1, 0, 0, 0), OpusSetup.from(listOf(head(channels = 1))))
    }

    @Test fun leavesOtherLayoutsToTheSystem() {
        assertNull(OpusSetup.from(listOf(head(channels = 6, family = 1))))
        assertNull(OpusSetup.from(listOf(head(channels = 2, family = 1))))
        assertNull(OpusSetup.from(listOf("NotOpus!".toByteArray() + ByteArray(11))))
        assertNull(OpusSetup.from(emptyList()))
    }

    @Test fun samplesAreCutTowardZeroAsInC2() {
        // 1 ns de moins que 312 échantillons : 311,99995… donne 311.
        assertEquals(311L, OpusSetup.from(listOf(head(), ns(6_499_999)))!!.codecDelay)
    }
}

class OpusFrontTrimTest {
    @Test fun dropsTheCodecDelayAtTheStart() {
        val t = OpusFrontTrim(codecDelay = 312, seekPreRoll = 3840)
        assertEquals(960 - 312, t.keep(960))
        assertEquals(312, t.offsetFrames)
        assertEquals(960, t.keep(960))
        assertEquals(0, t.offsetFrames)
    }

    @Test fun dropsThePreRollAfterAFlushAcrossPackets() {
        val t = OpusFrontTrim(codecDelay = 312, seekPreRoll = 3840)
        t.keep(960)
        t.onFlush()
        repeat(4) { assertEquals(0, t.keep(960)) } // 3840 = 4 paquets entiers
        assertEquals(960, t.keep(960))
    }

    @Test fun timeZeroBringsBackTheCodecDelay() {
        val t = OpusFrontTrim(codecDelay = 312, seekPreRoll = 3840)
        t.keep(960)
        t.onFlush()
        t.beforeDecode(0L)
        assertEquals(648, t.keep(960))
    }
}
