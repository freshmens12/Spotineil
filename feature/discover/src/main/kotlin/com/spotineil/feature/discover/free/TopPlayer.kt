package com.spotineil.feature.discover.free

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.feature.discover.R

/**
 * The small player that shows at the top of Now playing once the cover has scrolled fully away:
 * the same mini-player bar as at the bottom of the screen (cover, title, artist, Play/Pause,
 * Next and a thin progress line), sliding in under the header. It is shown on every phone and
 * every cover style except Immersive, whose artwork stays pinned behind the controls. Tapping
 * the bar scrolls back to the cover. While party mode is locked its transport buttons are
 * disabled.
 */
@Composable
internal fun TopPlayerElement(
    visible: Boolean,
    imageUrl: String?,
    title: String,
    artist: String,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    transportLocked: Boolean,
    headerBottom: Dp,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onScrollToTop: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(tween(280)) { -it / 2 } + fadeIn(tween(220)),
        exit = slideOutVertically(tween(230)) { -it / 2 } + fadeOut(tween(180)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize().padding(top = headerBottom).testTag("top_mini_bar_outer")) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clickable(onClick = onScrollToTop, onClickLabel = stringResource(R.string.yt_top_soft))
                    .testTag("top_mini_bar"),
            ) {
                Box(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CoverImage(imageUrl, null, Modifier.size(42.dp), shape = RoundedCornerShape(6.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(
                                title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                artist, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = onPlayPause, enabled = !transportLocked, modifier = Modifier.testTag("top_bar_play_pause")) {
                            Icon(
                                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                stringResource(if (isPlaying) R.string.yt_pause else R.string.free_play),
                            )
                        }
                        IconButton(onClick = onNext, enabled = !transportLocked, modifier = Modifier.testTag("top_bar_next")) {
                            Icon(Icons.Rounded.SkipNext, stringResource(R.string.yt_next))
                        }
                    }
                    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(fraction)
                            .fillMaxHeight(0.12f)
                            .background(MaterialTheme.colorScheme.primary)
                            .testTag("top_bar_progress"),
                    )
                }
            }
        }
    }
}
