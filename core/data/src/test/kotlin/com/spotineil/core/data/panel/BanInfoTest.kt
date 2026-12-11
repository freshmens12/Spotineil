package com.spotineil.core.data.panel

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BanInfoTest {

    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `no ban fields means not banned`() {
        assertFalse(banInfoFrom(obj("""{"user_id":"u1"}""")).banned)
        assertFalse(banInfoFrom(null).banned)
        assertFalse(banInfoFrom(obj("""{"banned":false}""")).banned)
    }

    @Test
    fun `banned true carries expiry and support url, and no reason field exists to show`() {
        val info = banInfoFrom(
            obj("""{"banned":true,"reason":"internal note","expires_at":"2026-12-18T00:00:00Z","support_url":"https://spotineil.vercel.app/support"}"""),
        )
        assertTrue(info.banned)
        assertEquals("2026-12-18T00:00:00Z", info.expiresAt)
        assertEquals("https://spotineil.vercel.app/support", info.supportUrl)
    }

    @Test
    fun `permanent ban has no expiry`() {
        val info = banInfoFrom(obj("""{"banned":true,"expires_at":null}"""))
        assertTrue(info.banned)
        assertNull(info.expiresAt)
    }

    @Test
    fun `stable device id is deterministic, distinct per phone, and rejects placeholders`() {
        val a = stableDeviceId("abc123device")
        val b = stableDeviceId("abc123device")
        val c = stableDeviceId("otherphone999")
        assertEquals(a, b)
        assertTrue(a != null && a != c)
        assertEquals(64, a?.length)
        assertNull(stableDeviceId(null))
        assertNull(stableDeviceId("  "))
        assertNull(stableDeviceId("9774d4536010d444"))
    }
}
