package com.spotineil.core.data.repository

import android.content.Context
import com.spotineil.core.data.panel.PanelClient
import com.spotineil.core.data.panel.PanelRepository
import com.spotineil.core.data.panel.SharedComment
import com.spotineil.core.data.panel.SharedPlaylistState
import com.spotineil.core.model.PlayableMedia
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * A playlist that several phones can change, joined by a short code. The songs still live in
 * Room; this keeps the code, the revision and the people for each shared playlist, and copies
 * changes between the phone and the panel.
 *
 * The whole list is sent, so the newest change wins: if the shared list moved on, this phone
 * takes it; if this phone changed first, it sends its list. Nothing here is needed to play.
 */
@Singleton
class SharedPlaylistRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val client: PanelClient,
    private val panel: PanelRepository,
    private val playlists: UserPlaylistRepository,
    private val json: Json,
) {
    private val prefs = context.getSharedPreferences("shared_playlists", Context.MODE_PRIVATE)

    /** The code when this playlist is shared, or null. */
    fun codeOf(playlistId: String): String? = prefs.getString("code:$playlistId", null)

    /** The names of the people in the shared playlist, as the panel last said. */
    fun membersOf(playlistId: String): List<String> =
        prefs.getString("members:$playlistId", null)?.split(SEP)?.filter { it.isNotBlank() }.orEmpty()

    /** How many people are editing this shared playlist right now (last 20 s). 0 on an older panel. */
    fun activeCountOf(playlistId: String): Int = prefs.getInt("active:$playlistId", 0)

    /** The names of the people editing right now. */
    fun activeMembersOf(playlistId: String): List<String> =
        prefs.getString("activeNames:$playlistId", null)?.split(SEP)?.filter { it.isNotBlank() }.orEmpty()

    /** Makes this playlist shared. Returns its code, or null when the panel cannot be reached. */
    suspend fun share(playlistId: String): String? = withContext(Dispatchers.IO) {
        if (!panel.isConfigured) return@withContext null
        val name = playlists.nameOf(playlistId) ?: return@withContext null
        val state = client.sharePlaylist(panel.deviceId, name, encodedSongs(playlistId)) ?: return@withContext null
        remember(playlistId, state)
        state.code
    }

    /** Joins a code and copies its songs into a new playlist on this phone. */
    suspend fun join(code: String): String? = withContext(Dispatchers.IO) {
        if (!panel.isConfigured) return@withContext null
        val clean = code.trim().uppercase().filter { it.isLetterOrDigit() }
        if (clean.length < 4) return@withContext null
        val state = client.joinSharedPlaylist(panel.deviceId, clean) ?: return@withContext null
        val id = playlists.create(state.name.ifBlank { clean }, decodeSongs(state.tracks))
        remember(id, state)
        id
    }

    /**
     * Brings the shared list and this phone's list back together. Returns true when the songs on
     * this phone changed (the caller can then say so).
     */
    suspend fun refresh(playlistId: String): Boolean = withContext(Dispatchers.IO) {
        val code = codeOf(playlistId) ?: return@withContext false
        if (!panel.isConfigured) return@withContext false
        val state = client.sharedPlaylist(panel.deviceId, code) ?: return@withContext false
        val local = encodedSongs(playlistId)
        val knownRev = prefs.getInt("rev:$playlistId", 0)
        if (state.rev > knownRev) {
            playlists.replaceSongs(playlistId, decodeSongs(state.tracks))
            remember(playlistId, state)
            true
        } else if (local != state.tracks) {
            val rev = client.pushSharedTracks(panel.deviceId, code, local)
            if (rev != null) prefs.edit().putInt("rev:$playlistId", rev).apply()
            savePresence(playlistId, state)
            false
        } else {
            savePresence(playlistId, state)
            false
        }
    }

    /** Comments on one song of the shared playlist, or null when unavailable (old panel, offline). */
    suspend fun comments(playlistId: String, mediaId: String): List<SharedComment>? = withContext(Dispatchers.IO) {
        val code = codeOf(playlistId) ?: return@withContext null
        if (!panel.isConfigured) return@withContext null
        client.sharedPlaylistComments(panel.deviceId, code, mediaId)
    }

    /** Adds a comment on a song. Null when the playlist is not shared or the panel refused. */
    suspend fun addComment(playlistId: String, mediaId: String, text: String): SharedComment? = withContext(Dispatchers.IO) {
        val code = codeOf(playlistId) ?: return@withContext null
        if (!panel.isConfigured) return@withContext null
        client.addSharedPlaylistComment(panel.deviceId, code, mediaId, text)
    }

    /** Deletes the caller's own comment. False when the playlist is not shared or the panel refused. */
    suspend fun deleteComment(playlistId: String, id: String): Boolean = withContext(Dispatchers.IO) {
        val code = codeOf(playlistId) ?: return@withContext false
        if (!panel.isConfigured) return@withContext false
        client.deleteSharedPlaylistComment(panel.deviceId, code, id)
    }

    /** Stops sharing on this phone. The shared copy stays on the panel for its other members. */
    fun stopSharing(playlistId: String) {
        prefs.edit()
            .remove("code:$playlistId")
            .remove("rev:$playlistId")
            .remove("members:$playlistId")
            .remove("active:$playlistId")
            .remove("activeNames:$playlistId")
            .apply()
    }

    private fun remember(playlistId: String, state: SharedPlaylistState) {
        prefs.edit()
            .putString("code:$playlistId", state.code)
            .putInt("rev:$playlistId", state.rev)
            .apply()
        savePresence(playlistId, state)
    }

    private fun savePresence(playlistId: String, state: SharedPlaylistState) {
        prefs.edit()
            .putString("members:$playlistId", state.members.joinToString(SEP))
            .putInt("active:$playlistId", state.activeCount)
            .putString("activeNames:$playlistId", state.activeMembers.joinToString(SEP))
            .apply()
    }

    private suspend fun encodedSongs(playlistId: String): List<String> =
        playlists.currentSongs(playlistId).map { json.encodeToString(PlayableMedia.serializer(), it) }

    private fun decodeSongs(tracks: List<String>): List<PlayableMedia> =
        tracks.mapNotNull { runCatching { json.decodeFromString(PlayableMedia.serializer(), it) }.getOrNull() }

    private companion object {
        const val SEP = "\u0001"
    }
}
