package com.spotineil.core.player

import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.model.VoiceCommand
import com.spotineil.core.model.VoiceCommands
import com.spotineil.core.model.toPlayable
import javax.inject.Inject
import javax.inject.Singleton

/** What a spoken command did, so the screen can say it back in one short line. */
sealed interface VoiceResult {
    data class Started(val title: String) : VoiceResult
    data object Resumed : VoiceResult
    data object Paused : VoiceResult
    data object NextSong : VoiceResult
    data object PreviousSong : VoiceResult
    data class Seeked(val ms: Long) : VoiceResult
    data class SpeedChanged(val speed: Float) : VoiceResult
    data object NotFound : VoiceResult
    data object NothingPlaying : VoiceResult
    data object NotUnderstood : VoiceResult
}

/**
 * Runs one spoken phrase: a song to play, or a control ("pause", "next", "forward 10 seconds",
 * "2x speed"). Shared by the car mode mic, the Home mic and the player so they all understand
 * the same words.
 */
@Singleton
class VoiceCommandRunner @Inject constructor(
    private val player: PlaybackController,
    private val catalog: InnerTubeCatalogRepository,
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
