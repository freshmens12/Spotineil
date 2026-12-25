package com.spotineil.core.data

import com.spotineil.core.data.repository.SpotineilBackup
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

/** The backup file keeps playlist folders and each playlist's folderId; old files still decode. */
class BackupFoldersTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun foldersAndFolderIdRoundTrip() {
        val backup = SpotineilBackup(
            appVersion = "1.29.0",
            playlists = listOf(SpotineilBackup.PlaylistRow("p1", "Chill", 1, 2, null, folderId = "f1")),
            playlistFolders = listOf(SpotineilBackup.FolderRow("f1", "Moods", 0, 3)),
        )
        val text = json.encodeToString(SpotineilBackup.serializer(), backup)
        val back = json.decodeFromString(SpotineilBackup.serializer(), text)
        assertEquals(listOf(SpotineilBackup.FolderRow("f1", "Moods", 0, 3)), back.playlistFolders)
        assertEquals("f1", back.playlists.single().folderId)
        assertTrue(back.customSmartPlaylists.isEmpty())
    }

    @Test
    fun oldBackupWithoutFoldersStillDecodes() {
        val old = """{"format":1,"appVersion":"1.27.0","createdAt":5,"playlists":[{"id":"p1","name":"Old","createdAt":1,"updatedAt":2,"source":null}]}"""
        val back = json.decodeFromString(SpotineilBackup.serializer(), old)
        assertEquals(1, back.playlists.size)
        assertNull(back.playlists.single().folderId)
        assertTrue(back.playlistFolders.isEmpty())
        assertTrue(back.customSmartPlaylists.isEmpty())
    }
}
