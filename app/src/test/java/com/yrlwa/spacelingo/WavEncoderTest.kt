package com.yrlwa.spacelingo

import com.yrlwa.spacelingo.audio.WavEncoder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavEncoderTest {
    @Test
    fun writesCanonicalHeaderAndPcmData() {
        val samples = shortArrayOf(0, 100, -100, 32767)
        val wav = WavEncoder.encode(samples, 24000)
        assertEquals(44 + samples.size * 2, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
        val header = ByteBuffer.wrap(wav, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + samples.size * 2, header.getInt(4))
        assertEquals(1, header.getShort(20).toInt())
        assertEquals(1, header.getShort(22).toInt())
        assertEquals(24000, header.getInt(24))
        assertEquals(48000, header.getInt(28))
        assertEquals(16, header.getShort(34).toInt())
        assertEquals(samples.size * 2, header.getInt(40))
        val body = ByteBuffer.wrap(wav, 44, samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        val decoded = ShortArray(samples.size) { body.short }
        assertArrayEquals(samples, decoded)
    }
}
