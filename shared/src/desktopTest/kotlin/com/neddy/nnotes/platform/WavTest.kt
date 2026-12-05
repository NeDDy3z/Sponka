package com.neddy.nnotes.platform

import java.io.File
import javax.sound.sampled.AudioFormat
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WavTest {
    private val format = AudioFormat(16_000f, 16, 1, true, false)

    /** [ms] of a tone at [amplitude] (0 to 1), as 16-bit little-endian samples. */
    private fun tone(ms: Int, amplitude: Double): ByteArray {
        val n = 16 * ms
        return ByteArray(n * 2).also { b ->
            for (i in 0 until n) {
                val v = (sin(2 * PI * 440 * i / 16_000.0) * amplitude * 32767).toInt()
                b[2 * i] = v.toByte()
                b[2 * i + 1] = (v shr 8).toByte()
            }
        }
    }

    @Test
    fun aRecordingResumedIntoTheSameFileReadsBackWhole() {
        val file = File.createTempFile("rec", ".wav").apply { delete() }
        WavAppender(file, format).use { it.append(tone(1000, 0.05), 32_000) }
        WavAppender(file, format).use { it.append(tone(1000, 0.9), 32_000) }
        assertEquals(2000, audioDurationMs(file))
        val peaks = AudioPeaks.read(file, 2000)!!
        val quiet = peaks[10].toInt() and 0xff
        val loud = peaks[200].toInt() and 0xff
        assertEquals(255, loud)
        assertTrue("quiet half $quiet should sit well under the loud one", quiet in 1..120)
    }
}
