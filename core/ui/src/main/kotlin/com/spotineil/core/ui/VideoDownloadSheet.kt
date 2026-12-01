package com.spotineil.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.designsystem.theme.sheetContainer
import com.spotineil.core.model.DownloadFormat
import com.spotineil.core.model.DownloadSettings
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.VideoChoice
import com.spotineil.core.model.VideoDownloadSettings
import com.spotineil.core.model.VideoFileFormat
import com.spotineil.core.model.VideoSize
import com.spotineil.core.player.video.MusicVideos
import com.spotineil.core.player.video.VideoExport
import com.spotineil.core.player.youtube.YouTubeDownloader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** A size that can be picked, and whether this phone can convert it (MKV always works). */
class VideoOption(val size: VideoSize, val canConvert: Boolean)

/** What the sheet shows about a song's music video. */
sealed interface VideoOptions {
    data object Loading : VideoOptions
    data object None : VideoOptions
    data object Failed : VideoOptions
    class Ready(
        val videoId: String,
        val durationMs: Long,
        val soundBytes: Long?,
        val options: List<VideoOption>,
        /** What is picked to begin with (Settings → Video downloads). */
        val usual: VideoDownloadSettings,
    ) : VideoOptions {
        /** The usual size, or else the closest smaller one (or the smallest there is). */
        internal val usualOption: VideoOption
            get() = options.lastOrNull { it.size.quality <= usual.quality } ?: options.first()
    }
}

@HiltViewModel
class VideoDownloadViewModel @Inject constructor(
    private val videos: MusicVideos,
    private val catalog: InnerTubeCatalogRepository,
    private val downloader: YouTubeDownloader,
    private val settings: SettingsRepository,
) : ViewModel() {

    val downloads: StateFlow<DownloadSettings?> = settings.settings.map { it.downloads }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    suspend fun options(media: PlayableMedia): VideoOptions = try {
        val video = videos.find(media)
        if (video == null) {
            VideoOptions.None
        } else {
            val stream = catalog.resolveVideo(video.id).getOrThrow()
            withContext(Dispatchers.Default) {
                val sizes = pickableSizes(stream.sizes).map { VideoOption(it, VideoExport.canConvert(it)) }
                VideoOptions.Ready(video.id, stream.durationMs, stream.audioBytes, sizes, settings.settings.first().downloads.video)
            }
        }
    } catch (e: CancellationException) {
        // A lookup that ran out of time isn't the sheet being closed.
        if (e is TimeoutCancellationException) VideoOptions.Failed else throw e
    } catch (_: Exception) {
        VideoOptions.Failed
    }

    fun download(media: PlayableMedia, choice: VideoChoice) = downloader.downloadVideo(media, choice)
}

/** [wanted], unless this phone can't make that kind of file in this size. */
internal fun VideoOption.formatFor(wanted: VideoFileFormat): VideoFileFormat =
    if (wanted.needsH264 && !canConvert) VideoFileFormat.Mkv else wanted

/** 720p and up, one of each; when a video has nothing that big, the best it has. */
internal fun pickableSizes(sizes: List<VideoSize>): List<VideoSize> {
    val each = sizes.groupBy { it.quality }.values.map { same -> same.maxBy { it.width.toLong() * it.height } }.sortedBy { it.quality }
    return each.filter { it.quality >= 720 }.ifEmpty { each.takeLast(1) }
}

/**
 * Saves a song ([onSong] gets the kind of file, when that is asked) or its music video, in the
 * picked size and kind of file. When Settings says not to ask, the usual ones are used.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VideoDownloadSheet(
    media: PlayableMedia,
    onDismiss: () -> Unit,
    onSong: (DownloadFormat?) -> Unit,
    viewModel: VideoDownloadViewModel = hiltViewModel(),
) {
    val music by viewModel.downloads.collectAsStateWithLifecycle()
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember(media.mediaId) { mutableStateOf<VideoOptions>(VideoOptions.Loading) }
    LaunchedEffect(media.mediaId, attempt) {
        state = VideoOptions.Loading
        state = viewModel.options(media)
    }
    // The sheet keeps the place it opened at: move it when what it shows changes size.
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(state, music != null) {
        if (state != VideoOptions.Loading) {
            withFrameNanos { }
            sheet.expand()
        }
    }
    fun download(video: VideoOptions.Ready, size: VideoSize, format: VideoFileFormat) {
        viewModel.download(media, VideoChoice(video.videoId, size, format, video.durationMs, video.soundBytes))
        onDismiss()
    }
    ModalBottomSheet(
        containerColor = sheetContainer(),
        onDismissRequest = onDismiss,
        sheetState = sheet,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
                .testTag("video_download_sheet"),
        ) {
            Text(stringResource(R.string.ui_download), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            // In a list, or when the next song starts meanwhile, it's good to see which song this is.
            Text(
                listOf(media.title, media.artist).filter { it.isNotBlank() }.joinToString(" • "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val ask = music?.ask == true
            var songFormat by rememberSaveable(media.mediaId, music?.format) {
                mutableStateOf(music?.format ?: DownloadFormat.Automatic)
            }
            if (ask) {
                Text(
                    stringResource(R.string.ui_download_song),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                )
                SongFormatPicker(songFormat, { songFormat = it })
            }
            Button(
                onClick = { onSong(songFormat.takeIf { ask }); onDismiss() },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp).testTag("download_song"),
            ) {
                androidx.compose.material3.Icon(Icons.Rounded.MusicNote, null)
                Text(
                    stringResource(if (ask) R.string.ui_download_song_button else R.string.ui_download_song),
                    Modifier.padding(start = 8.dp),
                )
            }
            HorizontalDivider()
            Text(
                stringResource(R.string.ui_video_download_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
            )
            when (val s = state) {
                // As tall as the choices that usually follow, so nothing jumps when they arrive.
                VideoOptions.Loading -> Box(Modifier.fillMaxWidth().height(330.dp)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 16.dp))
                }
                VideoOptions.None -> Hint(stringResource(R.string.ui_video_none))
                VideoOptions.Failed -> {
                    Hint(stringResource(R.string.ui_video_sizes_failed))
                    TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.ui_try_again)) }
                }
                is VideoOptions.Ready -> Picker(s) { size, format -> download(s, size, format) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Picker(video: VideoOptions.Ready, onDownload: (VideoSize, VideoFileFormat) -> Unit) {
    var quality by rememberSaveable(video.videoId) { mutableIntStateOf(video.usualOption.size.quality) }
    var wanted by rememberSaveable(video.videoId) { mutableStateOf(video.usual.format) }
    val option = video.options.firstOrNull { it.size.quality == quality } ?: video.options.first()
    val format = option.formatFor(wanted)

    if (video.usual.ask) Choices(video, option, format, { quality = it }, { wanted = it })
    else Label(videoQualityName(option.size.quality) + " • " + format.name.uppercase())
    Hint(
        stringResource(
            if (option.canConvert) videoFormatHint(format) else R.string.ui_video_mkv_only,
        ),
    )
    val context = LocalContext.current
    val download = option.size.bytes?.let { picture -> video.soundBytes?.let { picture + it } }
    if (download != null) {
        fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(context, bytes)
        val file = VideoExport.expectedBytes(option.size, format, download, video.durationMs)
        Hint(
            if (format.needsH264) stringResource(R.string.ui_video_size_converted, size(download), size(file))
            else stringResource(R.string.ui_video_size, size(download)),
        )
    }
    Button(
        onClick = { onDownload(option.size, format) },
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("video_download"),
    ) {
        Text(stringResource(R.string.ui_video_download_button))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(
    video: VideoOptions.Ready,
    option: VideoOption,
    format: VideoFileFormat,
    onQuality: (Int) -> Unit,
    onFormat: (VideoFileFormat) -> Unit,
) {
    Label(stringResource(R.string.ui_video_quality))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        video.options.forEach { o ->
            FilterChip(
                selected = o === option,
                onClick = { onQuality(o.size.quality) },
                label = { Text(videoQualityName(o.size.quality)) },
                modifier = Modifier.testTag("video_quality_${o.size.quality}"),
            )
        }
    }
    Label(stringResource(R.string.ui_video_format))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VideoFileFormat.entries.forEach { f ->
            FilterChip(
                selected = f == format,
                onClick = { onFormat(f) },
                enabled = !f.needsH264 || option.canConvert,
                label = { Text(f.name.uppercase()) },
                modifier = Modifier.testTag("video_format_${f.extension}"),
            )
        }
    }
}

@Composable
private fun Label(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun Hint(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(vertical = 4.dp),
)

/** What a kind of video file is good for. */
@StringRes
fun videoFormatHint(format: VideoFileFormat): Int = when (format) {
    VideoFileFormat.Mp4 -> R.string.ui_video_mp4_hint
    VideoFileFormat.Mov -> R.string.ui_video_mov_hint
    VideoFileFormat.Avi -> R.string.ui_video_avi_hint
    VideoFileFormat.Mkv -> R.string.ui_video_mkv_hint
}

/** "1080p (Full HD)", "4K (2160p)", … */
@Composable
fun videoQualityName(quality: Int): String = when (quality) {
    1080 -> stringResource(R.string.ui_video_full_hd)
    1440 -> stringResource(R.string.ui_video_2k)
    2160 -> stringResource(R.string.ui_video_4k)
    else -> "${quality}p"
}
