package com.spotineil.core.player.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelingTest {

    @Test
    fun `leveling never makes anything quieter, and helps quiet songs most`() {
        var previous = Float.MAX_VALUE
        for (level in -60..0) {
            val change = Leveling.changeDb(level.toFloat())
            assertTrue("$level dB became $change dB louder", change >= 0f)
            assertTrue("a louder sound must not get a bigger boost", change <= previous)
            previous = change
        }
        assertEquals(10f, Leveling.changeDb(-30f), 0.01f) // a quiet song
        assertEquals(7f, Leveling.changeDb(-14f), 0.01f) // a typical one
        assertEquals(4f, Leveling.changeDb(-8f), 0.01f) // a very loud one
    }

    @Test
    fun `songs end up closer together`() {
        val quiet = -24f
        val loud = -8f
        val after = (loud + Leveling.changeDb(loud)) - (quiet + Leveling.changeDb(quiet))
        assertTrue("$after dB apart", after in 0f..(loud - quiet - 5f))
    }
}
