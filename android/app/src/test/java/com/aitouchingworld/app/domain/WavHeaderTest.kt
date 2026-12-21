package com.aitouchingworld.app.domain

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WavHeaderTest {

    @Test
    fun wavHeaderIsValid44ByteRiffHeader() {
        val samples = shortArrayOf(0, 100, -100, 32767, -32768)
        val bytes = PcmTools.wavBytes(samples, 16000)
        assertEquals(44 + samples.size * 2, bytes.size)

        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val riff = ByteArray(4)
        buffer.get(riff)
        assertArrayEquals("RIFF".toByteArray(Charsets.US_ASCII), riff)
        assertEquals(36 + samples.size * 2, buffer.int)
        val wave = ByteArray(4)
        buffer.get(wave)
        assertArrayEquals("WAVE".toByteArray(Charsets.US_ASCII), wave)
        val fmt = ByteArray(4)
        buffer.get(fmt)
        assertArrayEquals("fmt ".toByteArray(Charsets.US_ASCII), fmt)
        assertEquals(16, buffer.int)
        assertEquals(1.toShort(), buffer.short) // PCM
        assertEquals(1.toShort(), buffer.short) // mono
        assertEquals(16000, buffer.int) // sample rate
        assertEquals(32000, buffer.int) // byte rate = rate * 1ch * 2bytes
        assertEquals(2.toShort(), buffer.short) // block align
        assertEquals(16.toShort(), buffer.short) // bits per sample
        val data = ByteArray(4)
        buffer.get(data)
        assertArrayEquals("data".toByteArray(Charsets.US_ASCII), data)
        assertEquals(samples.size * 2, buffer.int)
        for (expected in samples) {
            assertEquals(expected, buffer.short)
        }
    }

    @Test
    fun wavBase64DecodesToIdenticalBytes() {
        val samples = shortArrayOf(1, 2, 3)
        val bytes = PcmTools.wavBytes(samples, 16000)
        val decoded = Base64.getDecoder().decode(PcmTools.wavBase64(samples, 16000))
        assertArrayEquals(bytes, decoded)
    }

    @Test
    fun wavEmptySamplesStillHasValidHeader() {
        val bytes = PcmTools.wavBytes(ShortArray(0), 16000)
        assertEquals(44, bytes.size)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(4)
        assertEquals(36, buffer.int)
    }

    @Test
    fun mixToMonoAveragesChannels() {
        val stereo = shortArrayOf(100, 300, -100, -300, 1000, 2000)
        val mono = PcmTools.mixToMono(stereo, 2)
        assertArrayEquals(shortArrayOf(200, -200, 1500), mono)
    }

    @Test
    fun mixToMonoPassesThroughSingleChannel() {
        val input = shortArrayOf(5, 6, 7)
        val mono = PcmTools.mixToMono(input, 1)
        assertArrayEquals(input, mono)
        assertTrue(mono !== input)
    }

    @Test
    fun resampleHalvesLengthFor16kFrom32k() {
        val input = ShortArray(3200) { 1000 }
        val out = PcmTools.resampleMono(input, 32000, 16000)
        assertEquals(1600, out.size)
        assertTrue(out.all { it == 1000.toShort() })
    }

    @Test
    fun resampleInterpolatesAndHandlesEdgeValues() {
        val input = shortArrayOf(0, 100)
        val out = PcmTools.resampleMono(input, 2000, 1000)
        assertEquals(1, out.size)
        assertEquals(0, out[0].toInt())
    }

    @Test
    fun resampleSameRateReturnsCopyAndRejectsInvalidInput() {
        val input = shortArrayOf(1, 2, 3)
        val same = PcmTools.resampleMono(input, 16000, 16000)
        assertArrayEquals(input, same)
        assertTrue(same !== input)
        assertEquals(0, PcmTools.resampleMono(input, 0, 16000).size)
        assertEquals(0, PcmTools.resampleMono(ShortArray(0), 44100, 16000).size)
    }
}
