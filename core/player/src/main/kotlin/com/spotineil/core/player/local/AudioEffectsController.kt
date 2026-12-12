package com.spotineil.core.player.local

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.spotineil.core.model.AudioSettings
import com.spotineil.core.model.EQ_BANDS_HZ
import kotlin.math.abs

/**
 * How volume leveling changes the volume. Everything gets [GAIN_DB] louder, and sound above
 * [THRESHOLD_DB] gives some of that back, but never more than all of it: so (before the limiter)
 * nothing ends up quieter than without leveling, and the quieter it was, the louder it gets.
 */
internal object Leveling {
    const val THRESHOLD_DB = -20f
    const val RATIO = 2f
    const val GAIN_DB = 10f

    /** The change in dB for sound at [levelDb] (0 = the loudest there is). */
    fun changeDb(levelDb: Float): Float = GAIN_DB - maxOf(0f, levelDb - THRESHOLD_DB) * (1f - 1f / RATIO)
}

/**
 * Settings → Sound, applied to the player's audio session:
 * - **Equalizer**: the 5 bands of [AudioSettings.gains], mapped onto the phone's own bands.
 * - **Volume leveling**: makes quiet songs louder, up to loud songs' level, which stay as loud as
 *   they were; a limiter then keeps peaks from distorting (Android 9+). See [Leveling].
 * - **Skip silence** and **podcast speed** (episodes only; music always plays at 1x).
 *
 * Effects that the phone doesn't support are skipped quietly.
 */
@OptIn(UnstableApi::class)
internal class AudioEffectsController(private val player: ExoPlayer) : Player.Listener {

    private var settings = AudioSettings()

    /**
     * The speed the listener chose for one podcast show, or null to use the app-wide podcast
     * speed. Set by [LocalPlaybackService] from the podcast settings on the phone.
     */
    var showSpeed: (feedUrl: String?) -> Float? = { null }

    /**
     * A speed chosen by voice ("2x speed") for whatever plays next too, or null for the normal
     * speed (music 1x, episodes their own speed). It stays until "normal speed" is said.
     */
    private var userSpeed: Float? = null
    private var sessionId = C.AUDIO_SESSION_ID_UNSET
    private var equalizer: Equalizer? = null
    private var leveler: DynamicsProcessing? = null

    fun start() {
        player.addListener(this)
        attach(player.audioSessionId)
    }

    fun update(new: AudioSettings) {
        settings = new
        applyEqualizer()
        applyLeveling()
        player.skipSilenceEnabled = new.skipSilence
        applySpeed(player.currentMediaItem)
    }

    fun release() {
        player.removeListener(this)
        releaseEffects()
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) = attach(audioSessionId)

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = applySpeed(mediaItem)

    private fun attach(id: Int) {
        if (id == C.AUDIO_SESSION_ID_UNSET || id == sessionId) return
        releaseEffects()
        sessionId = id
        applyEqualizer()
        applyLeveling()
    }

    private fun applyEqualizer() {
        if (!settings.eqEnabled || sessionId == C.AUDIO_SESSION_ID_UNSET) {
            equalizer?.enabled = false
            return
        }
        val eq = equalizer ?: runCatching { Equalizer(0, sessionId) }.getOrNull()?.also { equalizer = it } ?: return
        runCatching {
            val (minLevel, maxLevel) = eq.bandLevelRange.let { it[0].toInt() to it[1].toInt() }
            val gains = settings.gains
            for (band in 0 until eq.numberOfBands) {
                // The phone's band → the nearest of our 5 bands (centre frequencies in mHz).
                val hz = eq.getCenterFreq(band.toShort()) / 1000
                val nearest = EQ_BANDS_HZ.indices.minByOrNull { abs(EQ_BANDS_HZ[it] - hz) } ?: 0
                val level = (gains.getOrElse(nearest) { 0 } * 100).coerceIn(minLevel, maxLevel)
                eq.setBandLevel(band.toShort(), level.toShort())
            }
            eq.enabled = true
        }
    }

    private fun applyLeveling() {
        if (!settings.volumeLeveling || sessionId == C.AUDIO_SESSION_ID_UNSET) {
            leveler?.enabled = false
            return
        }
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) return
        val dp = leveler ?: runCatching { createLeveler(sessionId) }.getOrNull()?.also { leveler = it } ?: return
        runCatching { dp.enabled = true }
    }

    /** One-band compressor (evens out loudness) followed by a limiter (stops peaks clipping). */
    private fun createLeveler(session: Int): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2, // channels
            false, 0, // pre-EQ
            true, 1, // multi-band compressor: one band
            false, 0, // post-EQ
            true, // limiter
        ).build()
        val band = config.getMbcBandByChannelIndex(0, 0).apply {
            isEnabled = true
            cutoffFrequency = 20_000f
            attackTime = 10f
            releaseTime = 300f
            ratio = Leveling.RATIO
            threshold = Leveling.THRESHOLD_DB
            kneeWidth = 0f // a soft knee would turn down sounds just below the threshold too
            postGain = Leveling.GAIN_DB
        }
        config.setMbcBandAllChannelsTo(0, band)
        config.setLimiterAllChannelsTo(
            DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 20f, -1f, 0f),
        )
        return DynamicsProcessing(0, session, config)
    }

    private fun applySpeed(item: MediaItem?) {
        val extras = item?.mediaMetadata?.extras
        val isEpisode = extras?.getBoolean(EXTRA_IS_EPISODE) == true
        // A spoken speed wins over everything; then a speed set on the show; then Settings -> Sound.
        val speed = userSpeed ?: if (!isEpisode) 1f else {
            (showSpeed(extras?.getString(EXTRA_PODCAST_FEED)) ?: settings.podcastSpeed).coerceIn(0.5f, 3f)
        }
        if (player.playbackParameters.speed != speed) player.playbackParameters = PlaybackParameters(speed)
    }

    /** Re-read the speed for whatever is playing (after the listener changes a show's speed). */
    fun refreshSpeed() = applySpeed(player.currentMediaItem)

    /** Voice control: [speed] for the song now playing and the next ones; null returns to normal. */
    fun setUserSpeed(speed: Float?) {
        // "normal speed" (1x) clears the voice speed, so episodes get their own speed back.
        userSpeed = speed?.takeIf { it != 1f }?.coerceIn(0.25f, 3f)
        applySpeed(player.currentMediaItem)
    }

    private fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { leveler?.release() }
        equalizer = null
        leveler = null
    }
}
