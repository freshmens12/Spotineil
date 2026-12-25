package com.spotineil.core.player.local

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.spotineil.core.player.HearingProtection

/**
 * The session player's view of the raw player, with the chosen volume cap applied to every
 * volume read and write. Fades, the sleep fade and the party music level all go through the
 * media session, so they all obey the cap; notification, Bluetooth and car volume too.
 */
@OptIn(UnstableApi::class)
internal class VolumeCapPlayer(player: Player) : ForwardingPlayer(player) {
    override fun getVolume(): Float = super.getVolume().coerceAtMost(HearingProtection.capFraction)

    override fun setVolume(volume: Float) {
        super.setVolume(volume.coerceIn(0f, HearingProtection.capFraction))
    }
}
