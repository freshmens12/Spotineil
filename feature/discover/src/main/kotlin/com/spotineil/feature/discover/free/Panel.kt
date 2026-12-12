package com.spotineil.feature.discover.free

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.panel.PanelMessage
import com.spotineil.core.data.panel.PanelRepository
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Messages the owner sent from the panel. */
@HiltViewModel
class NotificationsViewModel @Inject constructor(
    private val panel: PanelRepository,
) : ViewModel() {

    // The repository's own list, live: a revoke arriving on the next poll (or a read tap)
    // shows here without reopening the screen.
    val messages: StateFlow<List<PanelMessage>> = panel.messages

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { panel.refreshMessages() }
            _loading.value = false
        }
    }

    /** The person opened this message: its unread dot goes away. */
    fun openMessage(message: PanelMessage) {
        panel.markRead(message.id)
    }

    fun markAllRead() {
        panel.markAllRead()
    }
}

/** Bell for the Home top row; shows how many messages are unread (red, like the unread dots). */
@Composable
internal fun NotificationsBell(unread: Int, onClick: () -> Unit, endPadding: androidx.compose.ui.unit.Dp = 8.dp) {
    Box(Modifier.padding(end = endPadding)) {
        IconButton(onClick = onClick) {
            Icon(
                Icons.Rounded.Notifications,
                contentDescription = stringResource(R.string.free_notifications),
                modifier = Modifier.size(26.dp),
            )
        }
        if (unread > 0) {
            Text(
                if (unread > 9) "9+" else unread.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onError,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-2).dp, y = 6.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error)
                    .padding(top = 2.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(nav: FreeNavigation, viewModel: NotificationsViewModel = hiltViewModel()) {
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.free_notifications)) },
                navigationIcon = {
                    IconButton(onClick = nav.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
                },
                actions = {
                    if (messages.any { !it.read }) {
                        TextButton(onClick = { viewModel.markAllRead() }) {
                            Text(stringResource(R.string.free_notifications_mark_all_read))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            when {
                loading && messages.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator()
                }
                messages.isEmpty() -> Text(
                    stringResource(R.string.free_notifications_empty),
                    Modifier.fillMaxSize().padding(32.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 16.dp),
                ) {
                    items(messages, key = { it.id }) { message ->
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            // Red dot while unread; an invisible spacer of the same size once
                            // read, so the cards stay aligned either way.
                            Box(
                                Modifier
                                    .padding(top = 18.dp, end = 10.dp)
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (message.read) Color.Transparent else MaterialTheme.colorScheme.error,
                                    ),
                            )
                            androidx.compose.material3.Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        viewModel.openMessage(message)
                                        nav.onMessage(message.body)
                                    },
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(
                                        message.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = if (message.read) FontWeight.Medium else FontWeight.Bold,
                                    )
                                    Text(
                                        message.body,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                    message.sentAt?.let {
                                        Text(
                                            it.take(10),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 8.dp),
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
}
