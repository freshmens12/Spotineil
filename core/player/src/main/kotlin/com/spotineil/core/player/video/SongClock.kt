package com.spotineil.core.player.video

import androidx.media3.common.Player

/**
 * The exact place in the song, straight from the player that makes the sound (other parts of the
 * app see an estimate that can be off by half a second). Music videos follow it. Nothing here can
 * change how the song plays. Main thread only.
 */
object SongClock {
    class Now(val mediaId: String, val positionMs: Long, val isPlaying: Boolean, val speed: Float)

    private var player: Player? = null

    internal fun attach(player: Player) {
        this.player = player
    }

    internal fun detach(player: Player) {
        if (this.player === player) this.player = null
    }

    /** Whether the song needs the internet more than a music video does (see [MusicFirst]). */
    internal fun needsInternet(): Boolean {
        val p = player ?: return false
        if (!p.playWhenReady) return false
        return MusicFirst.needsInternet(p.isLoading, p.playbackState == Player.STATE_BUFFERING, p.totalBufferedDuration)
    }

    /** What is playing on this phone right now, or null when nothing is. */
    fun now(): Now? {
        val p = player ?: return null
        val item = p.currentMediaItem ?: return null
        return Now(item.mediaId, p.currentPosition, p.isPlaying, p.playbackParameters.speed)
    }
}
