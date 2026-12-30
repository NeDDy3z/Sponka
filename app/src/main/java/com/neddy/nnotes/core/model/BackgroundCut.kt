package com.neddy.nnotes.core.model

import kotlin.math.abs

/** Clears areas of one colour out of a picture. A mask holds one byte a pixel: 0 is clear, 255 kept. */
object BackgroundCut {

    fun whole(size: Int): ByteArray = ByteArray(size) { -1 }

    /** [mask] with the areas joined to [starts] cleared too, where no channel is more than [tolerance] (0..255) off the start's own colour. */
    fun clear(pixels: IntArray, w: Int, h: Int, starts: List<Int>, tolerance: Int, mask: ByteArray): ByteArray {
        val out = mask.copyOf()
        val queue = IntArray(w * h)
        for (start in starts) {
            val seen = BooleanArray(w * h)
            val from = pixels[start]
            var head = 0
            var tail = 0
            fun visit(i: Int) {
                if (seen[i] || !near(pixels[i], from, tolerance)) return
                seen[i] = true
                queue[tail++] = i
            }
            visit(start)
            while (head < tail) {
                val i = queue[head++]
                out[i] = 0
                val x = i % w
                if (x > 0) visit(i - 1)
                if (x < w - 1) visit(i + 1)
                if (i >= w) visit(i - w)
                if (i < w * (h - 1)) visit(i + w)
            }
        }
        return out
    }

    private fun near(a: Int, b: Int, tolerance: Int): Boolean =
        abs((a and 0xFF) - (b and 0xFF)) <= tolerance &&
            abs((a ushr 8 and 0xFF) - (b ushr 8 and 0xFF)) <= tolerance &&
            abs((a ushr 16 and 0xFF) - (b ushr 16 and 0xFF)) <= tolerance &&
            abs((a ushr 24) - (b ushr 24)) <= tolerance
}
