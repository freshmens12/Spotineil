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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Person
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
import com.spotineil.core.data.repository.FollowedArtistsRepository
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.MessageState
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.model.FollowedArtist
import com.spotineil.core.model.NewRelease
import com.spotineil.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class FollowedArtistsViewModel @Inject constructor(
    private val repo: FollowedArtistsRepository,
) : ViewModel() {
    val followed: StateFlow<List<FollowedArtist>> = repo.followed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val releases: StateFlow<List<NewRelease>> = repo.newReleases
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    init { refresh() }

    /** Checks followed artists not checked in the last 24 hours (up to 10 per pass). */
    fun refresh() {
        if (_checking.value) return
        viewModelScope.launch {
            _checking.value = true
            runCatching { repo.refresh() }
            _checking.value = false
        }
    }

    fun unfollow(name: String) = viewModelScope.launch { repo.unfollow(name) }
}

@Composable
fun FollowedArtistsScreen(nav: FreeNavigation, viewModel: FollowedArtistsViewModel = hiltViewModel()) {
    val artists by viewModel.followed.collectAsStateWithLifecycle()
    val releases by viewModel.releases.collectAsStateWithLifecycle()
    val checking by viewModel.checking.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = nav.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.free_back)) }
            Text(
                stringResource(R.string.followed_artists_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        if (checking) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(
                    stringResource(R.string.followed_artists_checking),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (artists.isEmpty() && releases.isEmpty()) {
            MessageState(Icons.Rounded.Person, stringResource(R.string.followed_artists_empty), null)
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 16.dp)) {
                if (artists.isNotEmpty()) {
                    item(key = "artistsH") {
                        Text(
                            stringResource(R.string.followed_artists_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    items(artists, key = { "a:" + it.name.lowercase() }) { artist ->
                        Row(
                            Modifier.fillMaxWidth().clickable { nav.onArtist(artist.name, artist.channelId, artist.imageUrl) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverImage(
                                artist.imageUrl, artist.name, Modifier.size(56.dp),
                                shape = CircleShape, placeholderIcon = Icons.Rounded.Person,
                            )
                            Text(
                                artist.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            )
                            OutlinedButton(onClick = { viewModel.unfollow(artist.name) }) {
                                Text(stringResource(R.string.followed_artists_unfollow))
                            }
                        }
                    }
                }
                if (releases.isNotEmpty()) {
                    item(key = "releasesH") {
                        Text(
                            stringResource(R.string.new_releases_shelf),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    items(releases, key = { "r:" + it.artist.lowercase() + "|" + it.albumId }) { release ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                nav.onYtCollection(release.albumId, release.title, release.artist, release.artworkUrl)
                            }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverImage(
                                release.artworkUrl, release.title, Modifier.size(56.dp),
                                shape = RoundedCornerShape(4.dp), placeholderIcon = Icons.Rounded.Album,
                            )
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(
                                    release.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    release.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Home shelf: the new releases found for followed artists (hidden when there are none). */
@HiltViewModel
class NewReleasesShelfViewModel @Inject constructor(
    repo: FollowedArtistsRepository,
) : ViewModel() {
    val releases: StateFlow<List<NewRelease>> = repo.newReleases
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun NewReleasesShelf(nav: FreeNavigation, viewModel: NewReleasesShelfViewModel = hiltViewModel()) {
    val releases by viewModel.releases.collectAsStateWithLifecycle()
    if (releases.isEmpty()) return
    Box {
        Shelf(stringResource(R.string.new_releases_shelf), releases, key = { it.artist.lowercase() + "|" + it.albumId }) { r ->
            BigCard(r.title, r.artist, r.artworkUrl, {
                nav.onYtCollection(r.albumId, r.title, r.artist, r.artworkUrl)
            }, placeholderIcon = Icons.Rounded.Album)
        }
    }
}
