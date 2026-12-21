package com.aitouchingworld.app.domain

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.max
import kotlin.math.roundToInt

object PcmTools {
    fun mixToMono(samples: ShortArray, channels: Int): ShortArray {
        if (channels <= 1) return samples.copyOf()
        val frames = samples.size / channels
        val out = ShortArray(frames)
        for (frame in 0 until frames) {
            var sum = 0
            for (channel in 0 until channels) {
                sum += samples[frame * channels + channel].toInt()
            }
            out[frame] = (sum / channels).coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    fun resampleMono(input: ShortArray, fromRate: Int, toRate: Int): ShortArray {
        if (fromRate <= 0 || toRate <= 0 || input.isEmpty()) return ShortArray(0)
        if (fromRate == toRate) return input.copyOf()
        val outLength = max(1, (input.size.toLong() * toRate / fromRate).toInt())
        val out = ShortArray(outLength)
        val ratio = fromRate.toDouble() / toRate.toDouble()
        for (i in 0 until outLength) {
            val pos = i * ratio
            val i0 = pos.toInt().coerceAtMost(input.size - 1)
            val i1 = (i0 + 1).coerceAtMost(input.size - 1)
            val frac = pos - i0
            val value = input[i0] * (1.0 - frac) + input[i1] * frac
            out[i] = value.roundToInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    fun wavBytes(mono: ShortArray, sampleRate: Int): ByteArray {
        val dataSize = mono.size * 2
        val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(36 + dataSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(1)
        buffer.putInt(sampleRate)
        buffer.putInt(sampleRate * 2)
        buffer.putShort(2)
        buffer.putShort(16)
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)
        for (sample in mono) buffer.putShort(sample)
        return buffer.array()
    }

    fun wavBase64(mono: ShortArray, sampleRate: Int): String =
        Base64.getEncoder().encodeToString(wavBytes(mono, sampleRate))
}
