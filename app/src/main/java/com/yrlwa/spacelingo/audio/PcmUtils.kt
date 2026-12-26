package com.yrlwa.spacelingo.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

object PcmUtils {
    fun toLittleEndianBytes(samples: ShortArray, length: Int = samples.size): ByteArray {
        val buffer = ByteBuffer.allocate(length * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until length) buffer.putShort(samples[i])
        return buffer.array()
    }

    fun rms(samples: ShortArray, length: Int = samples.size): Double {
        if (length <= 0) return 0.0
        var sum = 0.0
        for (i in 0 until length) {
            val value = samples[i].toDouble()
            sum += value * value
        }
        return kotlin.math.sqrt(sum / length)
    }

    fun rmsDb(samples: ShortArray, length: Int = samples.size): Double {
        val rms = rms(samples, length)
        if (rms < 0.5) return -90.0
        return 20.0 * kotlin.math.log10(rms / 32768.0)
    }

    /** Maps -60..0 dBFS to a 0..1 bar height. */
    fun level(samples: ShortArray, length: Int = samples.size): Float {
        val db = rmsDb(samples, length)
        return ((db + 60.0) / 60.0).toFloat().coerceIn(0f, 1f)
    }
}
