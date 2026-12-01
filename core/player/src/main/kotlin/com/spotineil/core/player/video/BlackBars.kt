package com.spotineil.core.player.video

import kotlin.math.abs

/**
 * Black bars to cut off, the same on both sides: [x] of the width on the left and on the right,
 * [y] of the height at the top and at the bottom.
 */
data class Bars(val x: Float = 0f, val y: Float = 0f)

/**
 * Finds the black bars that are part of a video's own picture (a wide film inside a 16:9 video),
 * from small copies of it. A dark scene must never be mistaken for bars, so they only count once the
 * picture has begun sharply at the same place, on both sides, several times. As soon as anything
 * shows up inside them (text, or a picture that fills the screen), they're given up.
 *
 * Some videos change shape from scene to scene. The bars at the top and bottom follow that: the
 * picture is always as wide as the screen, so it doesn't move when they change. Without the ones at
 * the sides it gets bigger, so those are only cut off as far as they are there in the whole video.
 */
class BlackBars {

    /** Bars that stay the same for the whole video: the smallest there were. */
    private class Steady {
        private var edge = Int.MAX_VALUE
        private var confirmed = 0

        fun add(first: Int, last: Int, sharp: Boolean) {
            val bar = minOf(first, last)
            if (bar < edge - 1) confirmed = 0 // something was inside the bars: they were smaller, or none
            edge = minOf(edge, bar)
            if (sharp && abs(first - last) <= UNEVEN && bar - edge <= 1) confirmed++
        }

        val now: Int get() = if (confirmed >= CONFIRM) edge else 0
    }

    /** Bars that can be different in every scene. */
    private class Following {
        /** The sizes that were sure before: a video goes back and forth between a few. */
        private val known = ArrayList<Int>()
        private var candidate = -1
        private var times = 0
        var now = 0
            private set

        fun add(first: Int, last: Int, sharp: Boolean, lines: Int) {
            val bar = minOf(first, last)
            if (bar < now - 1) {
                // Something is inside the bars: right away to a smaller size that is known, or to none.
                now = known.filter { it <= bar + 1 }.maxOrNull() ?: 0
                times = 0
            }
            if (bar < LEAST * lines || bar > WIDE_MOST * lines || abs(first - last) > UNEVEN) return
            val before = known.firstOrNull { abs(it - bar) <= 1 }
            // In a dark scene the edge isn't clear, but a known place on both sides is enough.
            if (before == null && !sharp) return
            val size = before ?: bar
            if (size == now) {
                times = 0
                return
            }
            if (times > 0 && abs(size - candidate) <= 1) {
                times++
                candidate = minOf(candidate, size)
            } else {
                candidate = size
                times = 1
            }
            if (times >= if (known.isEmpty()) CONFIRM else AGAIN) {
                now = candidate
                times = 0
                if (now !in known && known.size < MAX_KNOWN) known += now
            }
        }
    }

    private val across = Steady()
    private val down = Following()
    private val downSteady = Steady()
    private var width = 0
    private var height = 0

    /** The bars to cut off now, as far as is sure. */
    val bars: Bars get() = Bars(part(across.now, width), part(down.now, height))

    /** Only the bars that are there in the whole video: for a place where the picture's size depends on them. */
    val steady: Bars get() = Bars(part(across.now, width), part(downSteady.now.takeIf { it <= WIDE_MOST * height } ?: 0, height))

    // One more line: the edge itself is often blurred.
    private fun part(bar: Int, lines: Int): Float =
        if (bar == 0 || lines == 0) 0f else ((bar + 1f) / lines).takeIf { it in LEAST..MOST } ?: 0f

    /** Looks at one picture ([pixels] as ARGB, always in the same size). */
    fun add(pixels: IntArray, width: Int, height: Int): Bars {
        this.width = width
        this.height = height
        fun lit(x: Int, y: Int) = brightness(pixels[y * width + x]) > BLACK
        fun bright(x: Int, y: Int) = brightness(pixels[y * width + x]) > BRIGHT

        val rows = BooleanArray(height)
        val columns = BooleanArray(width)
        for (y in 0 until height) for (x in 0 until width) if (lit(x, y)) {
            rows[y] = true
            columns[x] = true
        }
        val top = rows.indexOfFirst { it }
        if (top < 0) return bars // all black: says nothing
        val bottom = rows.indexOfLast { it }
        val left = columns.indexOfFirst { it }
        val right = columns.indexOfLast { it }

        // A real edge is bright along much of the whole side, right from the start. A dark scene gets
        // lighter slowly (so it is still dark just inside), and text, a logo or a spotlight on black
        // only touches a small part of it.
        fun rowBright(y: Int) = y in 0 until height && (0 until width).count { bright(it, y) } >= width * FILLED
        fun columnBright(x: Int) = x in 0 until width && (0 until height).count { bright(x, it) } >= height * FILLED

        val rowsSharp = rowBright(top + INSIDE) && rowBright(bottom - INSIDE)
        down.add(top, height - 1 - bottom, rowsSharp, lines = height)
        downSteady.add(top, height - 1 - bottom, rowsSharp)
        // Very wide side bars only belong to an upright video, and that one is as tall as the screen.
        val fits = left <= WIDE_MOST * width || top + (height - 1 - bottom) <= UNEVEN
        across.add(left, width - 1 - right, sharp = fits && columnBright(left + INSIDE) && columnBright(right - INSIDE))
        return bars
    }

    /** The strongest of the three colours: deep neon blue or red is clearly not black, however dark it counts as. */
    private fun brightness(argb: Int): Int = maxOf(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)

    private companion object {
        /** Compressed black isn't exactly 0. */
        const val BLACK = 24
        const val BRIGHT = 45
        const val INSIDE = 1
        const val FILLED = 0.45f
        const val UNEVEN = 2
        /** How often bars must be seen in a video that had none so far, and after that. */
        const val CONFIRM = 6
        const val AGAIN = 2
        const val MAX_KNOWN = 8
        const val LEAST = 0.015f
        /** The widest films have bars of 18%, a square picture has 22% at the sides. */
        const val WIDE_MOST = 0.25f
        /** An upright video inside a 16:9 one has bars of 34%. */
        const val MOST = 0.36f
    }
}
