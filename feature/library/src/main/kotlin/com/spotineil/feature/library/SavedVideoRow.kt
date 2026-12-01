package com.spotineil.feature.library

import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.model.SavedVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** "All ▾": what the Downloads page shows. */
@Composable
internal fun DownloadsFilterMenu(filter: DownloadsFilter, onFilter: (DownloadsFilter) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(onClick = { open = true }, modifier = Modifier.testTag("downloads_filter")) {
            Text(stringResource(filter.label()), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Icon(Icons.Rounded.ArrowDropDown, stringResource(R.string.library_filter))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DownloadsFilter.entries.forEach { f ->
                DropdownMenuItem(
                    text = { Text(stringResource(f.label())) },
                    onClick = { open = false; onFilter(f) },
                    trailingIcon = { if (f == filter) Icon(Icons.Rounded.Check, null) },
                    modifier = Modifier.testTag("downloads_filter_${f.name}"),
                )
            }
        }
    }
}

internal fun DownloadsFilter.label(): Int = when (this) {
    DownloadsFilter.All -> R.string.library_filter_all
    DownloadsFilter.Music -> R.string.library_filter_music
    DownloadsFilter.Videos -> R.string.library_filter_videos
}

/** A music video saved on the phone: tap to watch it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SavedVideoRow(video: SavedVideo, onOpen: () -> Unit, onLongClick: () -> Unit, onDelete: (() -> Unit)?) {
    val context = LocalContext.current
    val details = listOfNotNull(
        video.quality?.let { "${it}p" },
        video.format?.name?.uppercase(),
        video.sizeBytes.takeIf { it > 0 }?.let { android.text.format.Formatter.formatShortFileSize(context, it) },
    ).joinToString(" • ")
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onLongClick = onLongClick, onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            .testTag("saved_video"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VideoThumbnail(video, Modifier.size(width = 80.dp, height = 45.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(video.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.library_delete)) }
        }
    }
}

/** A picture from the video or, when Android can't make one (e.g. of an AVI), the song's cover. */
@Composable
private fun VideoThumbnail(video: SavedVideo, modifier: Modifier) {
    val resolver = LocalContext.current.contentResolver
    val picture by produceState<Bitmap?>(null, video.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { resolver.loadThumbnail(Uri.parse(video.uri), Size(320, 180), null) }.getOrNull()
        }
    }
    Box(modifier.clip(MaterialTheme.shapes.small)) {
        val shown = picture
        if (shown != null) {
            Image(shown.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            CoverImage(video.artworkUrl, null, Modifier.fillMaxSize(), placeholderIcon = Icons.Rounded.Videocam)
        }
    }
}
