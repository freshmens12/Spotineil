package com.spotineil.core.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.model.FollowedArtist
import com.spotineil.core.model.FollowedArtistFile
import com.spotineil.core.model.NewRelease
import com.spotineil.core.model.NewReleaseFile
import com.spotineil.core.model.ReleaseCandidate
import com.spotineil.core.model.detectNewReleases
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.followedArtistsDataStore: DataStore<Preferences> by preferencesDataStore(name = "followed_artists")

private const val MIN_CHECK_HOURS = 24
private const val MAX_ARTISTS_PER_PASS = 10
private const val MAX_RELEASES = 30
private const val HOUR_MS = 60L * 60 * 1000

/**
 * Artists followed on the phone and the new albums/singles found for them. Kept as two JSON lists
 * in a DataStore; nothing leaves the phone.
 */
@Singleton
class FollowedArtistsRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val catalog: InnerTubeCatalogRepository,
    private val json: Json,
) {
    private val store = context.followedArtistsDataStore

    /** Followed artists, in the order they were followed. */
    val followed: Flow<List<FollowedArtist>> = store.data.map { prefs ->
        prefs[KEY_ARTISTS]?.let { FollowedArtistFile.decode(it) }.orEmpty()
    }

    /** True while [name] is followed (case-insensitive). */
    fun isFollowed(name: String): Flow<Boolean> = followed.map { list ->
        val clean = name.trim()
        list.any { it.name.equals(clean, ignoreCase = true) }
    }

    /** New releases, newest first, kept to the last [MAX_RELEASES]. */
    val newReleases: Flow<List<NewRelease>> = store.data.map { prefs ->
        prefs[KEY_RELEASES]?.let { NewReleaseFile.decode(it) }.orEmpty()
            .sortedByDescending { it.foundAt }
            .take(MAX_RELEASES)
    }

    /** Adds [name]. Does nothing when it is already followed. */
    suspend fun follow(name: String, channelId: String?, imageUrl: String?) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        store.edit { prefs ->
            val current = prefs[KEY_ARTISTS]?.let { FollowedArtistFile.decode(it) }.orEmpty()
            if (current.any { it.name.equals(clean, ignoreCase = true) }) return@edit
            val next = current + FollowedArtist(
                name = clean,
                channelId = channelId,
                imageUrl = imageUrl,
                followedAt = System.currentTimeMillis(),
            )
            prefs[KEY_ARTISTS] = FollowedArtistFile.encode(next)
        }
    }

    /** Removes [name] and the new releases that belong to it. */
    suspend fun unfollow(name: String) {
        val clean = name.trim()
        store.edit { prefs ->
            val current = prefs[KEY_ARTISTS]?.let { FollowedArtistFile.decode(it) }.orEmpty()
            prefs[KEY_ARTISTS] = FollowedArtistFile.encode(current.filterNot { it.name.equals(clean, ignoreCase = true) })
            val releases = prefs[KEY_RELEASES]?.let { NewReleaseFile.decode(it) }.orEmpty()
            prefs[KEY_RELEASES] = NewReleaseFile.encode(releases.filterNot { it.artist.equals(clean, ignoreCase = true) })
        }
    }

    /** Adds artists from a backup file; artists already followed are kept as they are. */
    suspend fun addAll(artists: List<FollowedArtist>) {
        if (artists.isEmpty()) return
        store.edit { prefs ->
            val current = prefs[KEY_ARTISTS]?.let { FollowedArtistFile.decode(it) }.orEmpty()
            val have = current.mapTo(HashSet()) { it.name.lowercase() }
            val added = artists.filter { it.name.isNotBlank() && it.name.trim().lowercase() !in have }
            if (added.isNotEmpty()) prefs[KEY_ARTISTS] = FollowedArtistFile.encode(current + added)
        }
    }

    /**
     * Checks up to [MAX_ARTISTS_PER_PASS] followed artists not checked in the last 24 hours.
     * The first check only records the album ids already there. A failed artist is skipped.
     * Returns the new releases found in this pass.
     */
    suspend fun refresh(onProgress: (checked: Int, total: Int) -> Unit = { _, _ -> }): List<NewRelease> {
        val now = System.currentTimeMillis()
        val eligible = followed.first()
            .filter { it.lastCheckedAt == 0L || now - it.lastCheckedAt > MIN_CHECK_HOURS * HOUR_MS }
            .take(MAX_ARTISTS_PER_PASS)
        val found = mutableListOf<NewRelease>()
        var checked = 0
        for (original in eligible) {
            checked++
            runCatching {
                var artist = original
                val channel = artist.channelId ?: catalog.findArtist(artist.name).getOrNull()?.id
                if (channel != null && channel != artist.channelId) artist = artist.copy(channelId = channel)
                val page = channel?.let { catalog.artist(it).getOrNull() }
                if (page != null) {
                    val albumIds = page.albums.map { it.id }.distinct()
                    val stamp = System.currentTimeMillis()
                    if (artist.knownReleaseIds.isEmpty()) {
                        saveArtist(artist.copy(knownReleaseIds = albumIds, lastCheckedAt = stamp))
                    } else {
                        val candidates = page.albums.map {
                            ReleaseCandidate(it.id, it.name, it.images.firstOrNull()?.url, it.releaseDate)
                        }
                        val fresh = detectNewReleases(artist.knownReleaseIds.toSet(), candidates, artist.followedAt)
                        if (fresh.isNotEmpty()) {
                            val newOnes = fresh.map {
                                NewRelease(
                                    artist = artist.name,
                                    albumId = it.id,
                                    title = it.title,
                                    artworkUrl = it.artworkUrl,
                                    releaseDate = it.releaseDate,
                                    foundAt = stamp,
                                )
                            }
                            store.edit { prefs ->
                                val existing = prefs[KEY_RELEASES]?.let { NewReleaseFile.decode(it) }.orEmpty()
                                val have = existing.mapTo(HashSet()) { it.artist.lowercase() + "|" + it.albumId }
                                val merged = existing + newOnes.filter { (it.artist.lowercase() + "|" + it.albumId) !in have }
                                prefs[KEY_RELEASES] = NewReleaseFile.encode(merged)
                            }
                            found += newOnes
                        }
                        saveArtist(artist.copy(knownReleaseIds = (artist.knownReleaseIds + albumIds).distinct(), lastCheckedAt = stamp))
                    }
                }
            }
            onProgress(checked, eligible.size)
        }
        return found
    }

    /** Updates one followed artist; an artist removed during the check is not added back. */
    private suspend fun saveArtist(artist: FollowedArtist) {
        store.edit { prefs ->
            val current = prefs[KEY_ARTISTS]?.let { FollowedArtistFile.decode(it) }.orEmpty()
            if (current.none { it.name.equals(artist.name, ignoreCase = true) }) return@edit
            val next = current.map { if (it.name.equals(artist.name, ignoreCase = true)) artist else it }
            prefs[KEY_ARTISTS] = FollowedArtistFile.encode(next)
        }
    }

    private companion object {
        val KEY_ARTISTS = stringPreferencesKey("artists_json")
        val KEY_RELEASES = stringPreferencesKey("releases_json")
    }
}
