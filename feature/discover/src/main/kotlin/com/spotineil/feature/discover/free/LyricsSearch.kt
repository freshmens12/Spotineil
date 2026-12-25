package com.spotineil.feature.discover.free

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.repository.IndexProgress
import com.spotineil.core.data.repository.IndexedLyrics
import com.spotineil.core.data.repository.LyricsSearchRepository
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.normalizeLyricsSearch
import com.spotineil.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LyricsSearchViewModel @Inject constructor(
    private val repo: LyricsSearchRepository,
    private val freePlayer: FreePlayer,
) : ViewModel() {
    private val query = MutableStateFlow("")

    /** True once the query has at least 2 usable characters. */
    val searchable: StateFlow<Boolean> = query
        .map { normalizeLyricsSearch(it).isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    @OptIn(ExperimentalCoroutinesApi::class)
    val results: StateFlow<List<IndexedLyrics>> = query
        .flatMapLatest { q -> repo.search(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _progress = MutableStateFlow<IndexProgress>(IndexProgress.Idle)
    val progress: StateFlow<IndexProgress> = _progress.asStateFlow()

    private var indexJob: Job? = null

    init {
        // First open starts bringing the index up to date once.
        refreshIndex()
    }

    fun updateQuery(text: String) { query.value = text }

    /** Checks the saved songs whose lyrics are missing or older than 30 days (up to 400 per pass). */
    fun refreshIndex() {
        if (indexJob?.isActive == true) return
        indexJob = viewModelScope.launch {
            runCatching { repo.refreshIndex { _progress.value = it } }
        }
    }

    fun play(list: List<PlayableMedia>, index: Int): Boolean = freePlayer.playMixed(list, index)

    override fun onCleared() {
        indexJob?.cancel()
        super.onCleared()
    }
}

@Composable
fun LyricsSearchScreen(nav: FreeNavigation, viewModel: LyricsSearchViewModel = hiltViewModel()) {
    val results by viewModel.results.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val searchable by viewModel.searchable.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = nav.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.free_back)) }
            Text(
                stringResource(R.string.lyrics_search_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it; viewModel.updateQuery(it) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).focusRequester(focus),
            placeholder = { Text(stringResource(R.string.lyrics_search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            singleLine = true,
        )

        if (!searchable) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(stringResource(R.string.lyrics_search_type_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val status = when (val p = progress) {
                    is IndexProgress.Running -> listOf(stringResource(R.string.lyrics_search_status_running, p.checked, p.total))
                    is IndexProgress.Done -> if (p.missing > 0) {
                        listOf(
                            stringResource(R.string.lyrics_search_status_done),
                            stringResource(R.string.lyrics_search_status_missing, p.missing),
                        )
                    } else {
                        listOf(stringResource(R.string.lyrics_search_status_done))
                    }
                    IndexProgress.Idle -> emptyList()
                }
                status.forEach { line ->
                    Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
                TextButton(onClick = { viewModel.refreshIndex() }) {
                    Text(stringResource(R.string.lyrics_search_update))
                }
            }
        } else {
            val running = progress is IndexProgress.Running
            if (results.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(if (running) R.string.lyrics_search_checking else R.string.lyrics_search_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                val list = results.map { it.media }
                LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 16.dp)) {
                    itemsIndexed(results, key = { _, item -> item.media.mediaId }) { i, item ->
                        Row(
                            Modifier.fillMaxWidth().clickable { if (viewModel.play(list, i)) nav.onYouTubePlayer() }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverImage(item.media.artworkUrl, null, Modifier.size(48.dp), shape = RoundedCornerShape(4.dp))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(item.media.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    item.media.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.snippet.isNotBlank()) {
                                    Text(
                                        item.snippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
