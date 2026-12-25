package com.spotineil.core.player

import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.data.repository.LikedMediaRepository
import com.spotineil.core.data.repository.UserPlaylistSource
import com.spotineil.core.model.VoiceCommand
import com.spotineil.core.model.VoiceCommands
import com.spotineil.core.model.toPlayable
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** What a spoken command did, so the screen can say it back in one short line. */
sealed interface VoiceResult {
    data class Started(val title: String) : VoiceResult
    data object Resumed : VoiceResult
    data object Paused : VoiceResult
    data object NextSong : VoiceResult
    data object PreviousSong : VoiceResult
    data class Seeked(val ms: Long) : VoiceResult
    data class SpeedChanged(val speed: Float) : VoiceResult
    data class Shuffling(val count: Int) : VoiceResult
    data object NoLikedSongs : VoiceResult
    data class PlayingPlaylist(val name: String) : VoiceResult
    data class PlaylistNotFound(val name: String) : VoiceResult
    data class PlaylistEmpty(val name: String) : VoiceResult
    data class Liked(val title: String) : VoiceResult
    data class AlreadyLiked(val title: String) : VoiceResult
    data class Unliked(val title: String) : VoiceResult
    data class AlreadyUnliked(val title: String) : VoiceResult
    data object CannotLike : VoiceResult
    data object NotFound : VoiceResult
    data object NothingPlaying : VoiceResult
    data object NotUnderstood : VoiceResult
}

/**
 * Runs one spoken phrase: a song to play, or a control ("pause", "next", "forward 10 seconds",
 * "2x speed"), or a library action ("shuffle my liked songs", "play my playlist Road Trip",
 * "like this song"). Shared by the car mode mic, the Home mic and the player so they all
 * understand the same words.
 */
@Singleton
class VoiceCommandRunner @Inject constructor(
    private val player: PlaybackController,
    private val catalog: InnerTubeCatalogRepository,
    private val liked: LikedMediaRepository,
    private val userPlaylists: UserPlaylistSource,
) {

    suspend fun run(spoken: String): VoiceResult {
        val command = VoiceCommands.parse(spoken)
        val state = player.state.value
        return when (command) {
            VoiceCommand.Play -> when {
                state.track == null -> VoiceResult.NothingPlaying
                state.isPlaying -> VoiceResult.Resumed
                else -> {
                    player.togglePlayPause()
                    VoiceResult.Resumed
                }
            }
            VoiceCommand.Pause -> when {
                state.track == null -> VoiceResult.NothingPlaying
                !state.isPlaying -> VoiceResult.Paused
                else -> {
                    player.togglePlayPause()
                    VoiceResult.Paused
                }
            }
            VoiceCommand.Next -> if (state.track == null) {
                VoiceResult.NothingPlaying
            } else {
                player.next()
                VoiceResult.NextSong
            }
            VoiceCommand.Previous -> if (state.track == null) {
                VoiceResult.NothingPlaying
            } else {
                player.previous()
                VoiceResult.PreviousSong
            }
            is VoiceCommand.SeekBy -> {
                val duration = state.track?.durationMs ?: 0L
                val target = (state.positionMs + command.ms).coerceAtLeast(0L)
                player.seekTo(if (duration > 0) target.coerceAtMost(duration) else target)
                VoiceResult.Seeked(command.ms)
            }
            is VoiceCommand.Speed -> {
                player.setVoiceSpeed(command.speed)
                VoiceResult.SpeedChanged(command.speed)
            }
            VoiceCommand.ShuffleLiked -> {
                val songs = liked.liked.first()
                if (songs.isEmpty()) {
                    VoiceResult.NoLikedSongs
                } else {
                    val shuffled = songs.shuffled()
                    player.playMedia(shuffled, 0)
                    VoiceResult.Shuffling(shuffled.size)
                }
            }
            is VoiceCommand.PlayPlaylist -> {
                val playlists = userPlaylists.playlists.first()
                val matched = VoiceCommands.matchPlaylist(command.name, playlists.map { it.name })
                val playlist = playlists.firstOrNull { it.name == matched }
                if (playlist == null) {
                    VoiceResult.PlaylistNotFound(command.name)
                } else {
                    val songs = userPlaylists.songs(playlist.id).first()
                    if (songs.isEmpty()) {
                        VoiceResult.PlaylistEmpty(playlist.name)
                    } else {
                        player.playMedia(songs, 0)
                        VoiceResult.PlayingPlaylist(playlist.name)
                    }
                }
            }
            VoiceCommand.LikeCurrent, VoiceCommand.UnlikeCurrent -> {
                val track = state.track
                val media = track?.media
                when {
                    track == null || media == null || media.isLive -> VoiceResult.CannotLike
                    command == VoiceCommand.LikeCurrent ->
                        if (liked.isLiked(media.mediaId).first()) {
                            VoiceResult.AlreadyLiked(track.name)
                        } else {
                            liked.setLiked(media, true)
                            VoiceResult.Liked(track.name)
                        }
                    else ->
                        if (!liked.isLiked(media.mediaId).first()) {
                            VoiceResult.AlreadyUnliked(track.name)
                        } else {
                            liked.setLiked(media, false)
                            VoiceResult.Unliked(track.name)
                        }
                }
            }
            is VoiceCommand.PlayQuery -> {
                val songs = runCatching { catalog.searchSongs(command.query).getOrNull() }.getOrNull().orEmpty()
                if (songs.isEmpty()) {
                    VoiceResult.NotFound
                } else {
                    player.playMedia(songs.map { it.toPlayable() }, 0)
                    VoiceResult.Started(songs.first().songTitle)
                }
            }
            VoiceCommand.Unknown -> VoiceResult.NotUnderstood
        }
    }
}
