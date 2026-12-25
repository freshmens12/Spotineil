package com.spotineil.core.data.repository

import android.content.Context
import android.net.Uri
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.PortablePlaylist
import com.spotineil.core.model.PortablePlaylistFile
import com.spotineil.core.model.parseTextList
import com.spotineil.core.model.toPlayable
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Bigger than any real playlist file; anything larger is not one. */
private const val MAX_FILE_BYTES = 5 * 1024 * 1024

/** What an imported playlist file brought in. [missing] counts text-list lines not found. */
data class ImportedPlaylist(val playlistId: String, val name: String, val added: Int, val created: Boolean, val missing: Int = 0)

/**
 * Moving one playlist between phones without an account: write it to a file (Spotineil JSON, or an
 * M3U another player can read too) and read it back into a playlist here. A plain text list of
 * "Title - Artist" lines is searched song by song.
 */
@Singleton
class PlaylistTransferRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playlists: UserPlaylistRepository,
    private val youTube: YouTubeRepository,
) {
    suspend fun exportJson(target: Uri, playlistId: String) = export(target, playlistId, m3u = false)

    suspend fun exportM3u(target: Uri, playlistId: String) = export(target, playlistId, m3u = true)

    private suspend fun export(target: Uri, playlistId: String, m3u: Boolean) = withContext(Dispatchers.IO) {
        val name = playlists.nameOf(playlistId) ?: "Spotineil playlist"
        val songs = playlists.currentSongs(playlistId)
        val text = if (m3u) PortablePlaylistFile.encodeM3u(name, songs) else PortablePlaylistFile.encodeJson(name, songs)
        val out = context.contentResolver.openOutputStream(target, "wt") ?: error("Cannot write the file")
        out.use { it.write(text.encodeToByteArray()) }
    }

    /**
     * Reads a playlist file. With [into] the songs are added to that playlist; otherwise a new
     * playlist is made with the file's name.
     */
    suspend fun import(source: Uri, into: String? = null): ImportedPlaylist = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(source)?.use { input ->
            // A playlist file is a few kilobytes. Reading a video picked by mistake whole would
            // run the phone out of memory, so stop well before that.
            // (readNBytes would do this, but it only exists from Android 13.)
            val out = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(8 * 1024)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                out.write(chunk, 0, n)
                if (out.size() > MAX_FILE_BYTES) error("Not a playlist file")
            }
            val bytes = out.toByteArray()
            // Notepad and some other editors start the file with an invisible byte-order mark.
            bytes.decodeToString().removePrefix("\uFEFF")
        } ?: error("Cannot read the file")
        var missing = 0
        val file: PortablePlaylist = if (text.trimStart().startsWith("{")) {
            PortablePlaylistFile.decodeJson(text) ?: error("Not a playlist file")
        } else {
            PortablePlaylistFile.decodeM3u(text, "Imported playlist") ?: run {
                val entries = parseTextList(text)
                val resolved = mutableListOf<PlayableMedia>()
                var failed = 0
                for (entry in entries) {
                    val query = listOf(entry.title, entry.artist).filter { it.isNotBlank() }.joinToString(" ")
                    val results = runCatching { youTube.search(query) }.getOrDefault(emptyList())
                    val pick = if (entry.artist.isNotBlank()) {
                        results.firstOrNull { it.isBy(entry.artist) } ?: results.firstOrNull()
                    } else {
                        results.firstOrNull()
                    }
                    if (pick != null) resolved += pick.toPlayable() else failed++
                }
                if (resolved.isEmpty()) error("Not a playlist file")
                missing = failed
                PortablePlaylist(name = "Imported playlist", songs = resolved)
            }
        }
        val name = file.name.ifBlank { "Imported playlist" }
        val id = into ?: playlists.create(name)
        val added = playlists.add(id, file.songs)
        ImportedPlaylist(id, name, added, created = into == null, missing = missing)
    }
}
