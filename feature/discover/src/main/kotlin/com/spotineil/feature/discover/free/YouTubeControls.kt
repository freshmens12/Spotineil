package com.spotineil.feature.discover.free

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.spotineil.feature.discover.R

/**
 * The YouTube player's previous / play-pause / next row. Its own composable so it can be tested
 * without a player, a view-model or a navigation graph behind it.
 */
@Composable
internal fun YouTubePlaybackControls(
    loading: Boolean,
    playing: Boolean,
    buffering: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    canRestart: Boolean,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrevious, enabled = hasPrevious || canRestart, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.yt_previous), Modifier.size(36.dp))
        }
        FilledIconButton(
            onClick = onTogglePlayPause,
            modifier = Modifier.size(64.dp).testTag("yt_play_pause"),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.onSurface),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(36.dp),
                )
            } else {
                Icon(
                    if (playing || buffering) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    stringResource(if (playing || buffering) R.string.yt_pause else R.string.free_play),
                    Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.inverseOnSurface,
                )
            }
        }
        IconButton(onClick = onNext, enabled = hasNext, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.yt_next), Modifier.size(36.dp))
        }
    }
}
