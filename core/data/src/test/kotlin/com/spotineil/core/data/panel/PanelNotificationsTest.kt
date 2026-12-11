package com.spotineil.core.data.panel

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelNotificationsTest {

    private fun message(
        id: String,
        notificationId: String? = null,
        sentAt: String = "2026-12-11",
        read: Boolean = false,
    ) = PanelMessage(
        id = id,
        title = "Title $id",
        body = "Body $id",
        sentAt = sentAt,
        notificationId = notificationId,
        read = read,
    )

    @Test
    fun `fetched messages merge in by delivery id, newest first`() {
        val current = listOf(message("d1", sentAt = "2026-12-10"))
        val merged = mergePanelNotifications(current, listOf(message("d2", sentAt = "2026-12-11")), emptyList())

        assertEquals(listOf("d2", "d1"), merged.map { it.id })
    }

    @Test
    fun `revoke by delivery id removes an already-collected message`() {
        val current = listOf(message("d1", "n1"), message("d2", "n2"))
        val merged = mergePanelNotifications(current, emptyList(), listOf(PanelRevoked("d1", "n1")))

        assertEquals(listOf("d2"), merged.map { it.id })
    }

    @Test
    fun `revoke falls back to notification_id when the delivery id does not match`() {
        val current = listOf(message("d1", "n1"), message("d2", "n2"))
        val merged = mergePanelNotifications(current, emptyList(), listOf(PanelRevoked("gone", "n2")))

        assertEquals(listOf("d1"), merged.map { it.id })
    }

    @Test
    fun `revoke for an unknown or already-deleted id is a silent no-op`() {
        val current = listOf(message("d1"))
        val once = mergePanelNotifications(current, emptyList(), listOf(PanelRevoked("d1")))
        val twice = mergePanelNotifications(once, emptyList(), listOf(PanelRevoked("d1"), PanelRevoked("never-there")))

        assertEquals(emptyList<PanelMessage>(), once)
        assertEquals(once, twice)
    }

    @Test
    fun `empty revoked changes nothing`() {
        val current = listOf(message("d1", read = true))
        val merged = mergePanelNotifications(current, listOf(message("d2")), emptyList())

        assertEquals(listOf("d1", "d2"), merged.map { it.id }.sorted())
        assertTrue(merged.single { it.id == "d1" }.read)
    }

    @Test
    fun `read state survives a later poll that returns the same message again`() {
        val current = listOf(message("d1", read = true))
        val merged = mergePanelNotifications(current, listOf(message("d1")), emptyList())

        assertEquals(1, merged.size)
        assertTrue(merged.single().read)
    }

    @Test
    fun `parse reads notification_id on messages and the revoked array`() {
        val obj = Json.parseToJsonElement(
            """{"messages":[{"id":"d1","notification_id":"n1","title":"T","body":"B","sent_at":"2026-12-11"}],
               "revoked":[{"id":"d0","notification_id":"n0"}]}""",
        ).jsonObject

        val parsed = parseNotifications(obj)

        assertEquals("n1", parsed.messages.single().notificationId)
        assertEquals(PanelRevoked("d0", "n0"), parsed.revoked.single())
    }

    @Test
    fun `parse defaults revoked to empty when the field is missing`() {
        val obj = Json.parseToJsonElement(
            """{"messages":[{"id":"d1","title":"T","body":"B","sent_at":null}]}""",
        ).jsonObject

        val parsed = parseNotifications(obj)

        assertEquals(1, parsed.messages.size)
        assertEquals(emptyList<PanelRevoked>(), parsed.revoked)
        assertEquals(null, parsed.messages.single().notificationId)
    }

    @Test
    fun `parse still returns revokes when messages is missing, and skips malformed entries`() {
        val obj = Json.parseToJsonElement(
            """{"revoked":[{"id":"d1"},{"notification_id":"no-id"}]}""",
        ).jsonObject

        val parsed = parseNotifications(obj)

        assertEquals(emptyList<PanelMessage>(), parsed.messages)
        assertEquals(listOf("d1"), parsed.revoked.map { it.id })
        assertEquals(PanelNotifications(), parseNotifications(null))
    }
}
