package com.spotineil.feature.library

import androidx.navigation.NavController
import com.spotineil.core.model.SmartPlaylist
import kotlinx.serialization.Serializable

@Serializable
data class SmartPlaylistRoute(val playlistId: String)

/** The playlist this route points at, or null if the id is no longer one we know. */
internal val SmartPlaylistRoute.playlist: SmartPlaylist?
    get() = SmartPlaylist.getById(playlistId)

fun NavController.navigateToSmartPlaylist(playlist: SmartPlaylist) =
    navigate(SmartPlaylistRoute(playlist.id))
