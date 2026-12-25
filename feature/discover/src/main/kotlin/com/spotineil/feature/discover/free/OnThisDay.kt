package com.spotineil.feature.discover.free

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.repository.OnThisDaySongs
import com.spotineil.core.data.repository.PlayLogRepository
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.MessageState
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.model.PlayableMedia
import com.spotineil.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class OnThisDayViewModel @Inject constructor(
    private val playLog: PlayLogRepository,
    private val freePlayer: FreePlayer,
) : ViewModel() {
    private val _windows = MutableStateFlow<List<OnThisDaySongs>?>(null)
    val windows: StateFlow<List<OnThisDaySongs>?> = _windows.asStateFlow()

    init {
        viewModelScope.launch {
            _windows.value = runCatching { playLog.onThisDay() }.getOrDefault(emptyList())
        }
    }

    /** Plays [list] from [index]; true when the player is the YouTube one (caller opens it). */
    fun play(list: List<PlayableMedia>, index: Int): Boolean = freePlayer.playMixed(list, index)

    /** Plays [list] shuffled; true when the player is the YouTube one. */
    fun shuffle(list: List<PlayableMedia>): Boolean = freePlayer.playMixed(list.shuffled(), 0)
}

@Composable
fun OnThisDayScreen(nav: FreeNavigation, viewModel: OnThisDayViewModel = hiltViewModel()) {
    val windows by viewModel.windows.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = nav.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.free_back)) }
            Text(
                stringResource(R.string.on_this_day_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        val w = windows
        when {
            w == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            w.all { it.songs.isEmpty() } -> MessageState(Icons.Rounded.History, stringResource(R.string.on_this_day_empty), null)
            else -> LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 16.dp)) {
                w.forEachIndexed { index, section ->
                    item(key = "head$index") {
                        Text(
                            stringResource(if (index == 0) R.string.on_this_day_last_year else R.string.on_this_day_last_month),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    if (section.songs.isEmpty()) {
                        item(key = "empty$index") {
                            Text(
                                stringResource(R.string.on_this_day_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    } else {
                        val list = section.songs.map { it.media }
                        item(key = "actions$index") {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (viewModel.play(list, 0)) nav.onYouTubePlayer()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                                    Text(stringResource(R.string.free_play), Modifier.padding(start = 6.dp))
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (viewModel.shuffle(list)) nav.onYouTubePlayer()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp))
                                    Text(stringResource(R.string.free_shuffle), Modifier.padding(start = 6.dp))
                                }
                            }
                        }
                        itemsIndexed(section.songs, key = { i, s -> "s$index:$i:${s.media.mediaId}" }) { i, stat ->
                            Row(
                                Modifier.fillMaxWidth().clickable { if (viewModel.play(list, i)) nav.onYouTubePlayer() }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CoverImage(stat.media.artworkUrl, stat.media.title, Modifier.size(56.dp), shape = RoundedCornerShape(4.dp))
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(
                                        stat.media.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        stat.media.artist,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    stringResource(R.string.on_this_day_plays, stat.plays),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
