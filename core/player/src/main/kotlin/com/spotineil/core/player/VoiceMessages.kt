package com.spotineil.core.player

import android.content.Context
import java.util.Locale
import kotlin.math.abs

/** One short line for what a spoken command did, shown as a toast. */
fun VoiceResult.message(context: Context): String = when (this) {
    is VoiceResult.Started -> context.getString(R.string.voice_playing, title)
    VoiceResult.Resumed -> context.getString(R.string.voice_resumed)
    VoiceResult.Paused -> context.getString(R.string.voice_paused)
    VoiceResult.NextSong -> context.getString(R.string.voice_next)
    VoiceResult.PreviousSong -> context.getString(R.string.voice_previous)
    is VoiceResult.Seeked -> if (ms < 0) {
        context.getString(R.string.voice_back, abs(ms / 1000).toInt())
    } else {
        context.getString(R.string.voice_forward, (ms / 1000).toInt())
    }
    is VoiceResult.SpeedChanged -> context.getString(R.string.voice_speed, speedLabel(speed))
    is VoiceResult.Shuffling -> context.getString(R.string.voice_shuffling, count)
    VoiceResult.NoLikedSongs -> context.getString(R.string.voice_no_liked)
    is VoiceResult.PlayingPlaylist -> context.getString(R.string.voice_playlist_playing, name)
    is VoiceResult.PlaylistNotFound -> context.getString(R.string.voice_playlist_not_found, name)
    is VoiceResult.PlaylistEmpty -> context.getString(R.string.voice_playlist_empty, name)
    is VoiceResult.Liked -> context.getString(R.string.voice_liked, title)
    is VoiceResult.AlreadyLiked -> context.getString(R.string.voice_already_liked, title)
    is VoiceResult.Unliked -> context.getString(R.string.voice_unliked, title)
    is VoiceResult.AlreadyUnliked -> context.getString(R.string.voice_already_unliked, title)
    VoiceResult.CannotLike -> context.getString(R.string.voice_cannot_like)
    VoiceResult.NotFound -> context.getString(R.string.voice_not_found)
    VoiceResult.NothingPlaying -> context.getString(R.string.voice_nothing_playing)
    VoiceResult.NotUnderstood -> context.getString(R.string.voice_not_understood)
}

/** 2.0 → "2", 1.5 → "1.5". */
private fun speedLabel(speed: Float): String =
    if (speed == speed.toInt().toFloat()) speed.toInt().toString()
    else String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')
