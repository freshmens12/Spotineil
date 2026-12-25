package com.spotineil.core.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotineil.core.model.AutoplayBlock
import com.spotineil.core.model.AutoplayBlockFile
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.YOUTUBE_MEDIA_PREFIX
import com.spotineil.core.model.YouTubeVideo
import com.spotineil.core.model.blockedArtistKey
import com.spotineil.core.model.filterBlocked
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.autoplayBlocksDataStore: DataStore<Preferences> by preferencesDataStore(name = "autoplay_blocks")

/** Artists and songs hidden from radio and the automatic queue. Phone-only, not in the backup. */
@Singleton
class AutoplayBlockRepository @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val store = context.autoplayBlocksDataStore

    val blocks: Flow<List<AutoplayBlock>> = store.data.map { prefs ->
        prefs[KEY_BLOCKS]?.let { AutoplayBlockFile.decode(it) }.orEmpty()
    }

    suspend fun blockArtist(name: String) {
        val clean = name.trim()
        val key = blockedArtistKey(clean)
        if (key.isEmpty()) return
        store.edit { prefs ->
            val current = prefs[KEY_BLOCKS]?.let { AutoplayBlockFile.decode(it) }.orEmpty()
            val exists = current.any { it.mediaId.isBlank() && blockedArtistKey(it.artist) == key }
            if (exists) return@edit
            prefs[KEY_BLOCKS] = AutoplayBlockFile.encode(
                current + AutoplayBlock(artist = clean, addedAt = System.currentTimeMillis()),
            )
        }
    }

    suspend fun blockSong(media: PlayableMedia) {
        if (media.mediaId.isBlank()) return
        store.edit { prefs ->
            val current = prefs[KEY_BLOCKS]?.let { AutoplayBlockFile.decode(it) }.orEmpty()
            if (current.any { it.mediaId == media.mediaId }) return@edit
            prefs[KEY_BLOCKS] = AutoplayBlockFile.encode(
                current + AutoplayBlock(
                    artist = media.artist,
                    mediaId = media.mediaId,
                    title = media.title,
                    addedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    suspend fun unblock(block: AutoplayBlock) {
        store.edit { prefs ->
            val current = prefs[KEY_BLOCKS]?.let { AutoplayBlockFile.decode(it) }.orEmpty()
            prefs[KEY_BLOCKS] = AutoplayBlockFile.encode(current.filterNot { it == block })
        }
    }

    suspend fun clear() {
        store.edit { prefs -> prefs[KEY_BLOCKS] = AutoplayBlockFile.encode(emptyList()) }
    }

    suspend fun filterVideos(videos: List<YouTubeVideo>): List<YouTubeVideo> {
        val list = blocks.first()
        return videos.filterBlocked(list, { it.artist }, { YOUTUBE_MEDIA_PREFIX + it.id })
    }

    suspend fun filterMedia(songs: List<PlayableMedia>): List<PlayableMedia> {
        val list = blocks.first()
        return songs.filterBlocked(list, { it.artist }, { it.mediaId })
    }

    /** True when a song or artist block hides [artist]'s songs entirely. */
    suspend fun isArtistBlocked(artist: String): Boolean {
        val key = blockedArtistKey(artist)
        if (key.isEmpty()) return false
        return blocks.first().any { it.mediaId.isBlank() && blockedArtistKey(it.artist) == key }
    }

    private companion object {
        val KEY_BLOCKS = stringPreferencesKey("blocks_json")
    }
}
