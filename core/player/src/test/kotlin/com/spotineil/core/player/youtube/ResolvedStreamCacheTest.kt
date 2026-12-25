package com.spotineil.core.player.youtube

import com.spotineil.core.data.innertube.ResolvedYouTubeStream
import com.spotineil.core.model.AudioStreamQuality
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ResolvedStreamCacheTest {

    private fun stream(id: String, expiresAt: Long?) =
        ResolvedYouTubeStream(id, "https://example.invalid/$id", emptyMap(), expiresAt, null) { null }

    @After
    fun clear() = ResolvedStreamCache.clear()

    @Test
    fun aRecentLookupIsReusedUntilItGetsOld() {
        val t0 = 1_000_000_000L
        ResolvedStreamCache.put(stream("a", expiresAt = null), now = t0)
        assertNotNull(ResolvedStreamCache.get("a", now = t0 + 60_000))
        assertNull(ResolvedStreamCache.get("a", now = t0 + 16 * 60_000))
    }

    @Test
    fun aLinkAboutToExpireIsLookedUpAgain() {
        val t0 = 1_000_000_000L
        ResolvedStreamCache.put(stream("b", expiresAt = t0 + 90_000), now = t0)
        assertNull(ResolvedStreamCache.get("b", now = t0))
        ResolvedStreamCache.put(stream("c", expiresAt = t0 + 6 * 3_600_000), now = t0)
        assertNotNull(ResolvedStreamCache.get("c", now = t0 + 5 * 60_000))
        assertNull(ResolvedStreamCache.get("unknown", now = t0))
    }

    @Test
    fun highAndLowEntriesDoNotCollide() {
        val t0 = 1_000_000_000L
        val high = ResolvedYouTubeStream("song", "https://example.invalid/high", emptyMap(), null, 4_000_000L) { null }
        val low = ResolvedYouTubeStream("song", "https://example.invalid/low", emptyMap(), null, 1_000_000L) { null }
        ResolvedStreamCache.put(high, now = t0, quality = AudioStreamQuality.High)
        ResolvedStreamCache.put(low, now = t0, quality = AudioStreamQuality.Low)
        assertEquals("https://example.invalid/high", ResolvedStreamCache.get("song", now = t0, quality = AudioStreamQuality.High)?.directUrl)
        assertEquals("https://example.invalid/low", ResolvedStreamCache.get("song", now = t0, quality = AudioStreamQuality.Low)?.directUrl)
        assertNull(ResolvedStreamCache.get("song", now = t0, quality = AudioStreamQuality.Normal))
    }
}
