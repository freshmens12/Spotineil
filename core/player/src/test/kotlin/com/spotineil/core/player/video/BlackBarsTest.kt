package com.spotineil.core.player.video

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cutting off a part of the real picture would be worse than leaving the bars. */
class BlackBarsTest {

    private val w = 240
    private val h = 240
    private val random = Random(7)

    private fun gray(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    /** A picture inside bars of [x] columns and [y] rows; [light] gives each lit pixel's brightness. */
    private fun picture(x: Int, y: Int, light: (Int, Int) -> Int = { _, _ -> random.nextInt(60, 255) }) =
        IntArray(w * h) { i ->
            val px = i % w
            val py = i / w
            // Compressed black has some noise of its own.
            gray(if (px in x until w - x && py in y until h - y) light(px, py) else random.nextInt(0, 14))
        }

    private fun BlackBars.show(times: Int = 6, frame: () -> IntArray): Bars {
        repeat(times) { add(frame(), w, h) }
        return bars
    }

    @Test
    fun `a wide film in a 16 by 9 video loses its bars`() {
        // 2.25:1, like the video in the report: about 10.5% at the top and at the bottom.
        val bars = BlackBars().show { picture(0, 25) }
        assertEquals(0f, bars.x)
        assertEquals(26f / h, bars.y, 0.0001f)
    }

    @Test
    fun `deep neon colours count as a picture`() {
        // Like the blue bar scene "City Girl" starts with: too dark for its overall brightness.
        val blue = picture(0, 25).map { if (it and 0xFF > 14) (0xFF shl 24) or (15 shl 16) or (35 shl 8) or 120 else it }.toIntArray()
        assertEquals(26f / h, BlackBars().show { blue }.y, 0.0001f)
        val red = picture(0, 25).map { if (it and 0xFF > 14) (0xFF shl 24) or (110 shl 16) or (5 shl 8) or 20 else it }.toIntArray()
        assertEquals(26f / h, BlackBars().show { red }.y, 0.0001f)
    }

    @Test
    fun `an old 4 by 3 video loses its side bars`() {
        val bars = BlackBars().show { picture(30, 0) }
        assertEquals(31f / w, bars.x, 0.0001f)
        assertEquals(0f, bars.y)
    }

    @Test
    fun `bars all around are found too`() {
        val bars = BlackBars().show { picture(30, 25) }
        assertEquals(31f / w, bars.x, 0.0001f)
        assertEquals(26f / h, bars.y, 0.0001f)
    }

    @Test
    fun `a full picture is left alone`() {
        assertEquals(Bars(), BlackBars().show(20) { picture(0, 0) })
    }

    @Test
    fun `it takes several pictures to be sure`() {
        val b = BlackBars()
        assertEquals(Bars(), b.show(times = 5) { picture(0, 25) })
        assertTrue(b.show(times = 1) { picture(0, 25) }.y > 0f)
    }

    @Test
    fun `black and dark scenes say nothing`() {
        val b = BlackBars()
        assertEquals(Bars(), b.show(20) { picture(0, 0) { _, _ -> 0 } })
        // Slowly gets lighter towards the middle: no sharp edge.
        assertEquals(
            Bars(),
            b.show(20) { picture(0, 0) { x, y -> (minOf(x, w - 1 - x, y, h - 1 - y) / 2).coerceAtMost(255) } },
        )
        // They don't get in the way of finding real bars, either.
        assertTrue(BlackBars().apply { show(20) { picture(0, 0) { _, _ -> 0 } } }.show { picture(0, 25) }.y > 0f)
    }

    @Test
    fun `a title on black isn't a picture with bars`() {
        // Letters: every third column is lit, in a band across the middle.
        val bars = BlackBars().show(20) { picture(20, 70) { x, _ -> if (x % 3 == 0) 230 else 0 } }
        assertEquals(Bars(), bars)
    }

    @Test
    fun `a logo or a spotlight on black isn't a picture with bars`() {
        assertEquals(Bars(), BlackBars().show(20) { picture(70, 70) })
        assertEquals(Bars(), BlackBars().show(20) { picture(80, 30) })
        assertEquals(Bars(), BlackBars().show(20) { picture(30, 80) })
    }

    @Test
    fun `an upright video in a 16 by 9 one loses its side bars`() {
        assertEquals(83f / w, BlackBars().show { picture(82, 0) }.x, 0.0001f)
    }

    @Test
    fun `bars that are different on both sides are kept`() {
        val bars = BlackBars().show(20) { picture(0, 0) { _, y -> if (y < 30 || y >= h - 12) 0 else 200 } }
        assertEquals(Bars(), bars)
    }

    @Test
    fun `when the picture fills the screen after all, nothing is cut off any more`() {
        val b = BlackBars()
        assertTrue(b.show { picture(0, 25) }.y > 0f)
        b.add(picture(0, 0), w, h)
        assertEquals(Bars(), b.bars)
        // In a later scene they're cut off again, without the long wait.
        assertEquals(26f / h, b.show(2) { picture(0, 25) }.y, 0.0001f)
    }

    @Test
    fun `side bars that aren't there in the whole video are kept`() {
        // Cutting them off makes the picture bigger: it must not jump from scene to scene.
        val b = BlackBars()
        assertTrue(b.show { picture(30, 0) }.x > 0f)
        b.add(picture(0, 0), w, h)
        assertEquals(Bars(), b.bars)
        assertEquals(Bars(), b.show(20) { picture(30, 0) })
    }

    @Test
    fun `the bars follow a video that changes shape from scene to scene`() {
        // "City Girl" on a 720 px wide screen (405 px high): bars of 19, 35 and 43 px.
        val (a, b, c) = listOf(19, 35, 43).map { it * h / 405 }
        val finder = BlackBars()
        fun cut(bar: Int) = (bar + 1f) / h
        assertEquals(cut(a), finder.show { picture(0, a) }.y, 0.0001f)
        assertEquals(cut(b), finder.show(2) { picture(0, b) }.y, 0.0001f)
        assertEquals(cut(c), finder.show(2) { picture(0, c) }.y, 0.0001f)
        // Back to a taller picture: at once, because now some of it would be hidden.
        assertEquals(cut(a), finder.show(1) { picture(0, a) }.y, 0.0001f)
        assertEquals(cut(c), finder.show(2) { picture(0, c) }.y, 0.0001f)
        assertEquals(cut(b), finder.show(1) { picture(0, b) }.y, 0.0001f)
    }

    @Test
    fun `full screen only loses the bars that are always there`() {
        val finder = BlackBars()
        finder.show { picture(0, 25) }
        assertEquals(26f / h, finder.steady.y, 0.0001f)
        finder.show { picture(0, 11) }
        assertEquals(12f / h, finder.steady.y, 0.0001f)
        // Bigger bars in a later scene: the small video follows, full screen stays as it is.
        finder.show { picture(0, 25) }
        assertEquals(26f / h, finder.bars.y, 0.0001f)
        assertEquals(12f / h, finder.steady.y, 0.0001f)
    }

    @Test
    fun `in a dark scene a known size is enough, a new one isn't`() {
        // Only a small part of the edge is lit, like the motorbike scene in "City Girl".
        val dark = { x: Int, _: Int -> if (x in 100..150) 200 else 5 }
        val finder = BlackBars()
        assertEquals(Bars(), finder.show(20) { picture(0, 25, dark) })
        finder.show { picture(0, 25) }
        finder.show(2) { picture(0, 11) }
        assertEquals(12f / h, finder.bars.y, 0.0001f)
        assertEquals(26f / h, finder.show(2) { picture(0, 25, dark) }.y, 0.0001f)
        assertEquals(26f / h, finder.show(20) { picture(0, 40, dark) }.y, 0.0001f)
    }

    @Test
    fun `nothing visible stays cut off`() {
        // Whatever comes, after each picture only its black lines (and the blurred one) are hidden.
        val finder = BlackBars()
        repeat(400) {
            val bar = listOf(0, 0, 3, 11, 20, 25, 25, 25, 40)[random.nextInt(9)]
            repeat(random.nextInt(1, 9)) {
                val y = finder.add(picture(0, bar), w, h).y
                assertTrue("hid ${y * h} lines of a picture with bars of $bar", y * h <= bar + 2.01f)
            }
        }
    }

    @Test
    fun `text inside a bar brings the bars back`() {
        val b = BlackBars()
        assertTrue(b.show { picture(0, 25) }.y > 0f)
        val subtitle = picture(0, 25)
        for (x in 90 until 150 step 2) subtitle[(h - 10) * w + x] = gray(240)
        b.add(subtitle, w, h)
        assertEquals(0f, b.bars.y)
    }

    @Test
    fun `smaller bars are cut off once they are sure`() {
        val b = BlackBars()
        assertTrue(b.show { picture(0, 40) }.y > 0f)
        b.add(picture(0, 25), w, h)
        assertEquals(0f, b.bars.y)
        assertEquals(26f / h, b.show(1) { picture(0, 25) }.y, 0.0001f)
    }
}
