package com.spotineil.core.player.youtube

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.spotineil.core.common.BanGate
import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.data.repository.PlayLogRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.model.DownloadFormat
import com.spotineil.core.model.DownloadProblem
import com.spotineil.core.model.DownloadStatus
import com.spotineil.core.model.DownloadTask
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.Podcast
import com.spotineil.core.model.PodcastEpisode
import com.spotineil.core.model.VideoChoice
import com.spotineil.core.model.VideoFileFormat
import com.spotineil.core.model.YOUTUBE_MEDIA_PREFIX
import com.spotineil.core.player.R
import com.spotineil.core.player.video.AviWriter
import com.spotineil.core.player.video.PieceDownload
import com.spotineil.core.player.video.VideoExport
import com.spotineil.core.player.video.labelAsQuickTime
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Downloads YouTube songs into Music/Spotineil, where any music player (and Library → Downloads)
 * finds them.
 *
 * Songs wait in a list ([tasks], kept on the phone) and up to the "at the same time" setting download
 * together. The stream is fetched in 1 MB pieces into a partial file, so a download that stops (no
 * internet, paused, app closed) continues from where it was: by itself when the connection is back
 * or the app opens again, or with Resume. Then it is saved in the chosen format: as it is
 * (Opus → .opus, AAC → .m4a, no re-encoding), or converted to MP3 or M4A.
 */
@Singleton
class YouTubeDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val streams: YouTubeStreamDataSourceFactory,
    private val settings: SettingsRepository,
    private val catalog: InnerTubeCatalogRepository,
    private val playLog: PlayLogRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val notifying = Any()
    private val dir = File(context.filesDir, "downloads")
    private val storeFile = File(dir, "tasks.json")
    private val json = Json { ignoreUnknownKeys = true }

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())

    /** Every download, newest first. */
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()
    @Volatile private var maxParallel = 3
    @Volatile private var format = DownloadFormat.Automatic
    /** Only download on Wi-Fi; paused on mobile data. */
    @Volatile private var wifiOnly = false
    /** Most space saved songs + episodes may take (Settings); 0 = no limit. */
    @Volatile private var storageCapBytes = 0L
    private val capLock = Mutex()
    /** The folder picked in Settings (storage-access tree), or null for Music/Spotineil. */
    @Volatile private var folderUri: String? = null
    /** The folder picked for music videos, or null for Movies/Spotineil. */
    @Volatile private var videoFolderUri: String? = null
    @Volatile private var started = false
    /** Saved since the list last went quiet, for the "finished" message. Only used while holding [notifying]. */
    private var savedSongs = 0
    private var savedVideos = 0
    private var lastSaved = ""

    /** Loads the list and carries on with unfinished downloads. Called once when the app starts. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            dir.mkdirs()
            val saved = runCatching { json.decodeFromString<List<DownloadTask>>(storeFile.readText()) }.getOrDefault(emptyList())
            val loaded = saved.map {
                // Anything that was running when the app closed carries on.
                if (it.status == DownloadStatus.Downloading || it.status == DownloadStatus.Converting) it.copy(status = DownloadStatus.Queued) else it
            }
            // (Songs added in the meantime stay.)
            update { current -> current + loaded.filter { l -> current.none { it.id == l.id } } }
            settings.settings.map { it.downloads }.distinctUntilChanged().collect {
                maxParallel = it.maxParallel
                format = it.format
                folderUri = it.folderUri
                videoFolderUri = it.video.folderUri
                wifiOnly = it.wifiOnly
                storageCapBytes = it.storageCapGb.coerceAtLeast(0) * 1024L * 1024L * 1024L
                schedule()
                if (storageCapBytes > 0) scope.launch { enforceStorageCap() }
            }
        }
        watchNetwork()
    }

    /** The song comes from YouTube (and isn't a live stream), so it can be saved. */
    fun canDownload(media: PlayableMedia): Boolean = !media.isLive && videoId(media) != null

    /**
     * Of [items], the ones that can be downloaded and are not saved, queued or on their way
     * already. Used by "keep downloaded" so a playlist is never fetched twice.
     */
    fun notYetSaved(items: List<PlayableMedia>): List<PlayableMedia> {
        val known = _tasks.value.filter { it.status != DownloadStatus.Failed }.map { it.id }.toSet()
        return items.filter { media ->
            val id = videoId(media)
            id != null && !media.isLive && id !in known
        }
    }

    /**
     * Adds [media] to the downloads, as [format] (or the file type in Settings). False when it can't
     * be saved or is already on its way.
     */
    fun download(media: PlayableMedia, format: DownloadFormat? = null): Boolean {
        if (BanGate.banned.value) return false
        start()
        val id = videoId(media) ?: return false
        if (media.isLive) return false
        val existing = _tasks.value.firstOrNull { it.id == id }
        if (existing != null && (existing.isActive || existing.status == DownloadStatus.Paused)) {
            toast(context.getString(R.string.yt_download_already, media.title.ifBlank { id }))
            return false
        }
        partFile(id).delete()
        val task = DownloadTask(
            id = id,
            title = media.title.ifBlank { id },
            artist = media.artist,
            artworkUrl = media.artworkUrl,
            addedAt = System.currentTimeMillis(),
            format = format,
        )
        update { list -> listOf(task) + list.filter { it.id != id } }
        toast(context.getString(R.string.yt_download_started, task.title))
        schedule()
        return true
    }

    /** The task id a podcast episode is downloaded under (file-safe). */
    private fun episodeTaskId(episodeId: String): String =
        "podcast-" + URLEncoder.encode(episodeId, "UTF-8")

    /**
     * Saves one podcast episode from its own feed address, into the show's folder. Used by the
     * automatic podcast downloads; manual episode downloads can use it too. False when the
     * episode is already saved or on its way.
     */
    fun downloadEpisode(podcast: Podcast, episode: PodcastEpisode): Boolean {
        if (BanGate.banned.value) return false
        start()
        if (episode.audioUrl.isBlank()) return false
        val id = episodeTaskId(episode.id)
        val existing = find(id)
        // A failed episode is not retried by the next automatic pass (the Downloads list can
        // retry it by hand); otherwise a broken feed address would be fetched every pass.
        if (existing != null && (existing.isActive || existing.status == DownloadStatus.Paused || existing.status == DownloadStatus.Done || existing.status == DownloadStatus.Failed)) {
            return false
        }
        deleteParts(id)
        val task = DownloadTask(
            id = id,
            title = episode.title,
            artist = podcast.title,
            artworkUrl = episode.artworkUrl ?: podcast.artworkUrl,
            addedAt = System.currentTimeMillis(),
            folder = folderName(podcast.title),
            url = episode.audioUrl,
        )
        update { list -> listOf(task) + list.filter { it.id != id } }
        schedule()
        return true
    }

    /**
     * Downloads a whole album or playlist into its own folder ([name], inside the downloads folder),
     * numbered in its order, with a playlist file (.m3u8) so music players show it as one.
     * Returns how many songs were added (songs already on their way are left as they are).
     */
    fun downloadCollection(name: String, items: List<PlayableMedia>, format: DownloadFormat? = null): Int {
        if (BanGate.banned.value) return 0
        start()
        val folder = folderName(name)
        val now = System.currentTimeMillis()
        val tasks = items.mapIndexedNotNull { i, media ->
            val id = videoId(media) ?: return@mapIndexedNotNull null
            if (media.isLive) return@mapIndexedNotNull null
            DownloadTask(
                id = id,
                title = media.title.ifBlank { id },
                artist = media.artist,
                artworkUrl = media.artworkUrl,
                addedAt = now + i, // keeps the album's order in the queue
                folder = folder,
                track = i + 1,
                format = format,
            )
        }.distinctBy { it.id }
        val busy = _tasks.value.filter { it.isActive || it.status == DownloadStatus.Paused }.map { it.id }.toSet()
        val fresh = tasks.filter { it.id !in busy }
        if (fresh.isEmpty()) {
            toast(context.getString(R.string.yt_download_collection_none, name))
            return 0
        }
        fresh.forEach { partFile(it.id).delete() }
        val ids = fresh.map { it.id }.toSet()
        update { list -> fresh.reversed() + list.filter { it.id !in ids } }
        toast(context.resources.getQuantityString(R.plurals.yt_download_collection_started, fresh.size, fresh.size, name))
        schedule()
        return fresh.size
    }

    /**
     * Saves [media]'s music video in the size and kind of file that were picked. False when that
     * same one is already on its way.
     */
    fun downloadVideo(media: PlayableMedia, choice: VideoChoice): Boolean {
        if (BanGate.banned.value) return false
        start()
        // The same video can be saved in several sizes and kinds.
        val id = "video-${choice.videoId}-${choice.size.quality}-${choice.format.extension}"
        val existing = find(id)
        if (existing != null && (existing.isActive || existing.status == DownloadStatus.Paused)) {
            toast(context.getString(R.string.yt_download_already, media.title))
            return false
        }
        deleteParts(id)
        val task = DownloadTask(
            id = id,
            title = media.title,
            artist = media.artist,
            artworkUrl = media.artworkUrl,
            totalBytes = choice.size.bytes?.let { p -> choice.soundBytes?.let { p + it } },
            addedAt = System.currentTimeMillis(),
            video = choice,
        )
        update { list -> listOf(task) + list.filter { it.id != id } }
        toast(context.getString(R.string.yt_video_started, media.title))
        schedule()
        return true
    }

    /** Stops a download for now; [resume] continues it from where it was. */
    fun pause(id: String) {
        val task = find(id) ?: return
        if (!task.isActive) return
        updateTask(id) { it.copy(status = DownloadStatus.Paused) }
        jobs[id]?.cancel()
    }

    /** Continues a paused, failed or waiting download. */
    fun resume(id: String) {
        val task = find(id) ?: return
        if (task.status == DownloadStatus.Paused || task.status == DownloadStatus.Failed || task.status == DownloadStatus.WaitingForNetwork) {
            updateTask(id) { it.copy(status = DownloadStatus.Queued, problem = null) }
            schedule()
        }
    }

    /** Takes a song off the list (stopping it if needed). A saved file stays in Music/Spotineil. */
    fun remove(id: String) {
        jobs[id]?.cancel()
        update { list -> list.filter { it.id != id } }
        scope.launch { delay(500); if (find(id) == null) deleteParts(id) }
        schedule()
    }

    /** The saved music video at [fileUri] was deleted: takes it off the list. */
    internal fun forgetVideo(fileUri: String) {
        update { list -> list.filterNot { it.video != null && it.status == DownloadStatus.Done && it.fileUri == fileUri } }
    }

    /** Takes the saved songs and videos (of those that [include] says) off the list. Their files stay. */
    fun clearFinished(include: (DownloadTask) -> Boolean = { true }) {
        update { list -> list.filterNot { it.status == DownloadStatus.Done && include(it) } }
    }

    /**
     * Deletes the saved file of [id] from the phone and takes it off the list. False when Android
     * would not delete the file (it is then left on the list, so the screen stays honest).
     */
    suspend fun deleteSaved(id: String): Boolean = withContext(Dispatchers.IO) {
        val uri = find(id)?.fileUri
        val deleted = uri == null || deleteFile(Uri.parse(uri))
        if (deleted) remove(id)
        deleted
    }

    /** Deletes every saved file (of those [include] says) and clears them off the list. */
    suspend fun deleteFinished(include: (DownloadTask) -> Boolean = { true }): Int = withContext(Dispatchers.IO) {
        val done = _tasks.value.filter { it.status == DownloadStatus.Done && include(it) }
        val gone = done.filter { task -> task.fileUri?.let { deleteFile(Uri.parse(it)) } ?: true }
        val goneIds = gone.map { it.id }.toSet()
        update { list -> list.filterNot { it.id in goneIds } }
        gone.forEach { deleteParts(it.id) }
        gone.size
    }

    /**
     * Enforces the storage limit (Settings → Downloads): while saved songs and episodes take
     * more than the limit, delete the least recently played (never played counts from when it
     * was downloaded). Videos are never tidied away by this, and a file that will not delete
     * keeps its place and stops the tidy for that pass.
     */
    private suspend fun enforceStorageCap() {
        if (storageCapBytes <= 0) return
        capLock.withLock {
            val saved = _tasks.value.filter { it.status == DownloadStatus.Done && it.video == null }
            if (saved.isEmpty()) return@withLock
            val sizes = saved.associate { it.id to savedFileSize(it) }
            var total = sizes.values.sum()
            if (total <= storageCapBytes) return@withLock
            val lastPlayed = runCatching { playLog.lastPlayedAt() }.getOrDefault(emptyMap())
            val candidates = saved.sortedBy { task -> lastPlayed[playedMediaId(task)] ?: task.addedAt }
            for (task in candidates) {
                if (total <= storageCapBytes) break
                if (find(task.id)?.status != DownloadStatus.Done) continue
                if (deleteCappedFile(task)) {
                    total -= sizes[task.id] ?: 0L
                    remove(task.id)
                }
            }
        }
    }

    /** The media id this task is logged under in the play history. */
    private fun playedMediaId(task: DownloadTask): String =
        if (task.url != null) {
            "episode:" + runCatching { URLDecoder.decode(task.id.removePrefix("podcast-"), "UTF-8") }.getOrDefault(task.id)
        } else {
            YOUTUBE_MEDIA_PREFIX + task.id
        }

    /** Where a saved song or episode actually is: its kept uri, or its MediaStore row by name. */
    private fun savedFileUri(task: DownloadTask): Uri? {
        task.fileUri?.let { return runCatching { Uri.parse(it) }.getOrNull() }
        val name = task.fileName ?: return null
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val folder = task.folder
        val selection = if (folder != null) {
            "${MediaStore.Audio.Media.DISPLAY_NAME} = ? AND ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
        } else {
            "${MediaStore.Audio.Media.DISPLAY_NAME} = ?"
        }
        val args = if (folder != null) arrayOf(name, "%$folder%") else arrayOf(name)
        return runCatching {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.Audio.Media._ID),
                selection,
                args,
                null,
            )?.use { c -> if (c.moveToFirst()) ContentUris.withAppendedId(collection, c.getLong(0)) else null }
        }.getOrNull()
    }

    private fun savedFileSize(task: DownloadTask): Long {
        savedFileUri(task)?.let { uri ->
            runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L }
                .getOrDefault(0L)
                ?.takeIf { it > 0 }?.let { return it }
        }
        return task.totalBytes ?: task.bytesDone
    }

    private fun deleteCappedFile(task: DownloadTask): Boolean {
        // A file we cannot find (e.g. in a picked folder MediaStore does not index) must not
        // count as freed space: leave the task, and the loop moves on to the next candidate.
        val uri = savedFileUri(task) ?: return false
        return deleteFile(uri)
    }

    private fun deleteFile(uri: Uri): Boolean = try {
        if (DocumentsContract.isDocumentUri(context, uri)) {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        } else {
            context.contentResolver.delete(uri, null, null) > 0
        }
    } catch (_: Exception) {
        // It may have failed only because the file was already gone.
        !fileExists(uri)
    }

    private fun fileExists(uri: Uri): Boolean = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (_: Exception) {
        false
    }

    // ------------------------------------------------------------------------------- the queue

    private fun find(id: String) = _tasks.value.firstOrNull { it.id == id }

    private fun update(persist: Boolean = true, transform: (List<DownloadTask>) -> List<DownloadTask>) {
        val list = synchronized(lock) {
            transform(_tasks.value).also { _tasks.value = it }
        }
        if (persist) save(list)
        refreshNotification()
    }

    private fun updateTask(id: String, persist: Boolean = true, change: (DownloadTask) -> DownloadTask) =
        update(persist) { list -> list.map { if (it.id == id) change(it) else it } }

    private fun save(list: List<DownloadTask>) {
        synchronized(storeFile) {
            runCatching {
                dir.mkdirs()
                val tmp = File(dir, "tasks.json.tmp")
                tmp.writeText(json.encodeToString(list))
                if (!tmp.renameTo(storeFile)) {
                    storeFile.delete()
                    tmp.renameTo(storeFile)
                }
            }
        }
    }

    /** Pauses everything on its way (used when the panel bans this device/account). */
    fun pauseAllActive() {
        _tasks.value.filter { it.isActive }.forEach { pause(it.id) }
    }

    /** Starts waiting songs (oldest first) while there are free slots. */
    private fun schedule() {
        if (BanGate.banned.value) return
        if (wifiOnly && !isWifi()) {
            // Say so on the task instead of leaving it at "Queued" with no reason, so the UI
            // explains the wait and the network callback knows what to resume.
            holdForWifi()
            return
        }
        synchronized(lock) {
            val free = maxParallel - jobs.size
            if (free <= 0) return
            _tasks.value.filter { it.status == DownloadStatus.Queued && !jobs.containsKey(it.id) }
                .sortedBy { it.addedAt }
                .take(free)
                .forEach { task ->
                    _tasks.value = _tasks.value.map { if (it.id == task.id) it.copy(status = DownloadStatus.Downloading) else it }
                    val job = scope.launch { run(task.id) }
                    jobs[task.id] = job
                    job.invokeOnCompletion {
                        jobs.remove(task.id)
                        schedule()
                    }
                }
        }
        save(_tasks.value)
        refreshNotification()
    }

    private suspend fun run(id: String) {
        val task = find(id) ?: return
        val part = partFile(id)
        try {
            val choice = task.video
            if (choice != null) fetchVideo(task, choice) else if (task.url != null) fetchDirect(task, part) else fetch(task, part)
            updateTask(id) { it.copy(status = DownloadStatus.Converting, converted = null) }
            val name: String
            var uri: Uri? = null
            if (choice != null) {
                val saved = saveVideo(task, choice)
                name = saved.name
                uri = saved.uri
            } else {
                name = saveFile(task, part)
            }
            deleteParts(id)
            // Counted first: when this was the last download, the next line shows the message.
            synchronized(notifying) {
                if (choice != null) savedVideos++ else savedSongs++
                lastSaved = name
            }
            updateTask(id) { it.copy(status = DownloadStatus.Done, fileName = name, fileUri = uri?.toString()) }
            task.folder?.let { writePlaylistWhenComplete(it) }
            if (storageCapBytes > 0) enforceStorageCap()
        } catch (e: CancellationException) {
            throw e // paused or removed
        } catch (e: Throwable) {
            val status = if (e !is ConversionException && !isOnline()) DownloadStatus.WaitingForNetwork else DownloadStatus.Failed
            val problem = if (status == DownloadStatus.Failed && task.video != null) videoProblem(e) else null
            if (find(id)?.status != DownloadStatus.Paused) updateTask(id) { it.copy(status = status, problem = problem) }
            if (status == DownloadStatus.Failed) {
                task.folder?.let { writePlaylistWhenComplete(it) }
                if (task.video != null) toast(videoProblemText(problem), long = true)
            }
        }
    }

    // ------------------------------------------------------------------------------- download

    /** Fetches the stream into [part], continuing after what is already there. */
    @androidx.annotation.OptIn(UnstableApi::class)
    private suspend fun fetch(task: DownloadTask, part: File) {
        val source = streams.createDownloadSource()
        val uri = Uri.parse("ytmusic://video/${task.id}")
        var total = task.totalBytes
        dir.mkdirs()
        FileOutputStream(part, true).use { out ->
            var done = part.length()
            if (total != null && done >= total) return
            val buffer = ByteArray(64 * 1024)
            var failures = 0
            var lastReport = done
            // Speed: bytes over the last second or so, smoothed so the number doesn't jump around.
            var speed = 0L
            var windowBytes = done
            var windowStart = System.nanoTime()
            while (total == null || done < total) {
                coroutineContext.ensureActive()
                var piece = 0L
                var whole = false
                try {
                    source.open(DataSpec.Builder().setUri(uri).setPosition(done).setLength(CHUNK_BYTES).build())
                    val size = source.totalLength
                    if (size == null) {
                        // A stream that can't be fetched in pieces: it comes whole, from the start.
                        whole = true
                        if (done > 0) {
                            source.close()
                            out.channel.truncate(0)
                            done = 0
                            source.open(DataSpec.Builder().setUri(uri).build())
                        }
                    } else if (total != null && size != total) {
                        // YouTube gave a different version of the song: start that one from the top.
                        source.close()
                        out.channel.truncate(0)
                        done = 0
                        total = size
                        updateTask(task.id) { it.copy(bytesDone = 0, totalBytes = size) }
                        continue
                    } else if (total == null) {
                        total = size
                        updateTask(task.id) { it.copy(totalBytes = size) }
                    }
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = source.read(buffer, 0, buffer.size)
                        if (n == C.RESULT_END_OF_INPUT) break
                        if (n <= 0) continue
                        out.write(buffer, 0, n)
                        piece += n
                        done += n
                        if (done - lastReport >= 128 * 1024) {
                            lastReport = done
                            val now = System.nanoTime()
                            val elapsed = now - windowStart
                            if (elapsed >= 1_000_000_000L) {
                                val measured = (done - windowBytes) * 1_000_000_000L / elapsed
                                speed = if (speed == 0L) measured else (speed * 6 + measured * 4) / 10
                                windowBytes = done
                                windowStart = now
                            }
                            val d = done
                            val v = speed
                            updateTask(task.id, persist = false) { it.copy(bytesDone = d, bytesPerSecond = v) }
                        }
                    }
                    failures = 0
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    val d = done
                    updateTask(task.id) { it.copy(bytesDone = d) }
                    if (!isOnline()) throw e
                    failures++
                    if (failures > 3) throw e
                    delay(2_000L * failures) // a hiccup: try this piece again
                    continue
                } finally {
                    runCatching { source.close() }
                }
                val d = done
                updateTask(task.id) { it.copy(bytesDone = d) }
                if (whole || piece == 0L) break
            }
        }
    }

    // ------------------------------------------------------------------------------- music videos

    /**
     * Fetches a podcast episode straight from its feed address into [part], continuing with a
     * Range request after what is already there when the server allows it.
     */
    private suspend fun fetchDirect(task: DownloadTask, part: File) {
        val url = task.url ?: throw IOException("No address for this download")
        dir.mkdirs()
        var done = part.length()
        var total = task.totalBytes
        var failures = 0
        while (true) {
            coroutineContext.ensureActive()
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "Spotineil (Android)")
                    if (done > 0) setRequestProperty("Range", "bytes=$done-")
                }
                val code = conn.responseCode
                if (code == 416 && total != null && done >= total) return
                if (code != 200 && code != 206) throw IOException("HTTP $code")
                val append = code == 206 && done > 0
                if (!append) {
                    part.delete()
                    done = 0
                }
                if (code == 206) {
                    conn.getHeaderField("Content-Range")?.substringAfterLast('/')
                        ?.toLongOrNull()?.takeIf { it > 0 }?.let { total = it }
                } else {
                    conn.contentLengthLong.takeIf { it > 0 }?.let { total = it }
                }
                total?.let { t -> updateTask(task.id) { it.copy(totalBytes = t, bytesDone = done) } }
                conn.inputStream.use { input ->
                    FileOutputStream(part, append).use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var lastReport = done
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            done += n
                            if (done - lastReport >= 128 * 1024) {
                                lastReport = done
                                val d = done
                                updateTask(task.id, persist = false) { it.copy(bytesDone = d) }
                            }
                        }
                    }
                }
                val d = done
                updateTask(task.id) { it.copy(bytesDone = d, totalBytes = total) }
                if (total == null || done >= total) return
                throw IOException("Short read")
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                val d = done
                updateTask(task.id) { it.copy(bytesDone = d) }
                if (!isOnline()) throw e
                failures++
                if (failures > 3) throw e
                delay(2_000L * failures)
            } finally {
                conn?.disconnect()
            }
        }
    }

    private class NoSpaceException : IOException("Not enough space")

    /** Only one video is converted at a time: it takes all the phone's video hardware can do. */
    private val converting = Mutex()

    private fun pictureFile(id: String) = File(dir, "$id.picture")
    private fun soundFile(id: String) = File(dir, "$id.sound")

    /** Everything a download has kept on the phone so far (not its finished file). */
    private fun deleteParts(id: String) {
        for (end in listOf("part", "picture", "sound", "work", "tagged", "mp4", "mp3")) File(dir, "$id.$end").delete()
    }

    private suspend fun fetchVideo(task: DownloadTask, choice: VideoChoice) {
        val picture = pictureFile(task.id)
        val sound = soundFile(task.id)
        dir.mkdirs()
        var failures = 0
        while (true) {
            coroutineContext.ensureActive()
            try {
                val stream = catalog.resolveVideo(choice.videoId).getOrElse {
                    // A lookup that ran out of time looks like a cancelled download, but isn't one.
                    coroutineContext.ensureActive()
                    throw IOException("The video couldn't be found", it)
                }
                val size = stream.sizes.firstOrNull { it == choice.size }
                    ?: stream.sizes.firstOrNull { it.width == choice.size.width && it.height == choice.size.height }
                    ?: throw IOException("The video no longer comes in this size")
                // A new version of the video doesn't fit what was saved of the old one.
                val saved = find(task.id)?.video ?: choice
                if (saved.size != size) picture.delete()
                if (saved.soundBytes != stream.audioBytes) sound.delete()
                val total = size.bytes?.let { p -> stream.audioBytes?.let { p + it } }
                updateTask(task.id) { it.copy(totalBytes = total, video = saved.copy(size = size, soundBytes = stream.audioBytes)) }
                checkSpace(saved.copy(size = size), total, picture.length() + sound.length())

                val report = progressReporter(task.id)
                PieceDownload.save(sound, stream.audioBytes, stream.sound) { report(it + picture.length()) }
                val soundDone = sound.length()
                PieceDownload.save(picture, size.bytes, { stream.picture(size, it) }) { report(it + soundDone) }
                val done = picture.length() + soundDone
                updateTask(task.id) { it.copy(bytesDone = done, bytesPerSecond = 0) }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: NoSpaceException) {
                throw e
            } catch (e: Exception) {
                val before = find(task.id)?.bytesDone ?: 0L
                val now = picture.length() + sound.length()
                updateTask(task.id) { it.copy(bytesDone = now, bytesPerSecond = 0) }
                if (!isOnline()) throw e
                // Only tries without any progress count.
                if (now > before + CHUNK_BYTES) failures = 0
                failures++
                if (failures > 3) throw e
                delay(2_000L * failures)
            }
        }
    }

    /** The download, the finished file, and (when converting) the file in between all need room. */
    private fun checkSpace(choice: VideoChoice, total: Long?, alreadyHere: Long) {
        val download = total ?: return
        val finished = VideoExport.expectedBytes(choice.size, choice.format, download, choice.durationMs)
        val copies = if (choice.format == VideoFileFormat.Avi) 3 else 2
        val need = (download - alreadyHere).coerceAtLeast(0L) + finished * copies + SPARE_BYTES
        if (dir.usableSpace < need) throw NoSpaceException()
    }

    /** Shows how many bytes have arrived and how fast, a few times a second. */
    private fun progressReporter(id: String): (Long) -> Unit {
        var speed = 0L
        var windowBytes = -1L
        var windowStart = System.nanoTime()
        var lastShown = 0L
        return { done ->
            val now = System.nanoTime()
            if (windowBytes < 0) windowBytes = done
            val elapsed = now - windowStart
            if (elapsed >= 1_000_000_000L) {
                val measured = (done - windowBytes).coerceAtLeast(0L) * 1_000_000_000L / elapsed
                speed = if (speed == 0L) measured else (speed * 6 + measured * 4) / 10
                windowBytes = done
                windowStart = now
            }
            if (now - lastShown > 300_000_000L) {
                lastShown = now
                val v = speed
                updateTask(id, persist = false) { it.copy(bytesDone = done, bytesPerSecond = v) }
            }
        }
    }

    /** Makes the video file that was picked; returns its name. */
    private suspend fun saveVideo(task: DownloadTask, choice: VideoChoice): DownloadFolder.Saved {
        val picture = pictureFile(task.id)
        val sound = soundFile(task.id)
        val work = File(dir, "${task.id}.work")
        val mp4 = File(dir, "${task.id}.mp4")
        val mp3 = File(dir, "${task.id}.mp3")
        val size = find(task.id)?.video?.size ?: choice.size
        val job = coroutineContext
        val cancelled = { job.ensureActive() }
        var lastShown = -1
        // [from]..[to] is this step's share of the whole.
        fun progress(from: Float, to: Float): (Float) -> Unit = { p ->
            val all = from + (to - from) * p
            if ((all * 100).toInt() != lastShown) {
                lastShown = (all * 100).toInt()
                updateTask(task.id, persist = false) { it.copy(converted = all) }
            }
        }
        try {
            try {
                when (choice.format) {
                    VideoFileFormat.Mkv ->
                        VideoExport.toMkv(picture, sound, work, task.title, choice.durationMs, cancelled, progress(0f, 1f))
                    VideoFileFormat.Mp4, VideoFileFormat.Mov -> converting.withLock {
                        progress(0f, 1f)(0f) // its turn: no longer "waiting to convert"
                        VideoExport.toMp4(context, picture, sound, work, size, choice.durationMs, progress(0f, 1f))
                        if (choice.format == VideoFileFormat.Mov) labelAsQuickTime(work)
                    }
                    VideoFileFormat.Avi -> converting.withLock {
                        progress(0f, 1f)(0f)
                        VideoExport.toMp4(context, picture, sound, mp4, size, choice.durationMs, progress(0f, 0.85f))
                        AudioConvert.toMp3(sound, mp3, task.title, task.artist, cancelled)
                        VideoExport.toAvi(mp4, mp3, work, cancelled, progress(0.9f, 1f))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw ConversionException("The video couldn't be made", e)
            }
            val base = fileBaseName(task.title, task.artist, task.id)
            val name = "$base (Music Video, ${size.quality}p).${choice.format.extension}"
            return publishVideo(work, name, choice.format.mimeType, task.title)
        } finally {
            work.delete()
            mp4.delete()
            mp3.delete()
        }
    }

    /** Saves [file] in the folder picked for videos, or else in Movies/Spotineil. */
    private fun publishVideo(file: File, name: String, mime: String, title: String): DownloadFolder.Saved {
        videoFolderUri?.let { tree ->
            try {
                return DownloadFolder.save(context, Uri.parse(tree), null, name) { out ->
                    file.inputStream().use { it.copyTo(out, 256 * 1024) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The folder is gone or access was taken back: save in the usual place instead.
            }
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, mime)
            put(MediaStore.Video.Media.RELATIVE_PATH, VIDEO_FOLDER + "/")
            put(MediaStore.Video.Media.TITLE, title)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IOException("Could not create the file")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("Could not write the file")).use { out ->
                file.inputStream().use { it.copyTo(out, 256 * 1024) }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        val saved = resolver.query(uri, arrayOf(MediaStore.Video.Media.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
        return DownloadFolder.Saved(saved ?: name, uri)
    }

    private fun videoProblem(e: Throwable): DownloadProblem? = when {
        e is NoSpaceException -> DownloadProblem.NoSpace
        e.cause is AviWriter.TooBigException -> DownloadProblem.TooBig
        e is ConversionException -> DownloadProblem.NotConverted
        else -> null
    }

    private fun videoProblemText(problem: DownloadProblem?): String = context.getString(
        when (problem) {
            DownloadProblem.NoSpace -> R.string.yt_video_no_space
            DownloadProblem.TooBig -> R.string.yt_video_too_big
            DownloadProblem.NotConverted -> R.string.yt_video_not_converted
            null -> R.string.yt_video_failed
        },
    )

    // ------------------------------------------------------------------------------- saving

    private class ConversionException(message: String, cause: Throwable? = null) : IOException(message, cause)

    /** Saves the finished stream in the chosen format; returns the file name. */
    private suspend fun saveFile(task: DownloadTask, part: File): String {
        val job = coroutineContext
        val cancelled = { job.ensureActive() }
        val work = File(dir, "${task.id}.work")
        val tagged = File(dir, "${task.id}.tagged")
        try {
            val mime = AudioConvert.audioMime(part) ?: throw ConversionException("No audio in the stream")
            val base = fileBaseName(task.title, task.artist, task.id).let { name ->
                // "01 Artist - Title": keeps an album or playlist in order in any file list.
                task.track?.let { "%02d %s".format(java.util.Locale.ROOT, it, name) } ?: name
            }
            val wanted = task.format ?: format
            val (file, extension, fileMime) = try {
                when {
                    wanted == DownloadFormat.Mp3 -> {
                        AudioConvert.toMp3(part, work, task.title, task.artist, cancelled)
                        Triple(work, "mp3", "audio/mpeg")
                    }
                    wanted == DownloadFormat.M4a && mime != MediaFormat.MIMETYPE_AUDIO_AAC -> {
                        AudioConvert.toM4a(part, work, cancelled)
                        Triple(work, "m4a", "audio/mp4")
                    }
                    // Automatic (or M4A from an AAC stream): as it is, repackaged.
                    mime == MediaFormat.MIMETYPE_AUDIO_OPUS ->
                        if (remux(part, work, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)) {
                            val withTags = runCatching { OggOpusTags.write(work, tagged, task.title, task.artist) }.getOrDefault(false)
                            Triple(if (withTags) tagged else work, "opus", "audio/ogg")
                        } else {
                            Triple(part, "webm", "audio/webm")
                        }
                    mime == MediaFormat.MIMETYPE_AUDIO_AAC ->
                        if (remux(part, work, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)) Triple(work, "m4a", "audio/mp4") else Triple(part, "m4a", "audio/mp4")
                    // A podcast episode usually arrives as MP3 already: keep it as it is.
                    mime == MediaFormat.MIMETYPE_AUDIO_MPEG -> Triple(part, "mp3", "audio/mpeg")
                    else -> throw ConversionException("Unsupported audio: $mime")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ConversionException) {
                throw e
            } catch (e: Exception) {
                throw ConversionException("Conversion failed", e)
            }
            return publish(file, "$base.$extension", fileMime, task.title, task.artist, task.folder)
        } finally {
            work.delete()
            tagged.delete()
        }
    }

    /** Copies the audio samples of [src] into a new [format] container (no re-encoding). */
    private fun remux(src: File, dst: File, format: Int): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(src.path)
            val track = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            extractor.selectTrack(track)
            val trackFormat = extractor.getTrackFormat(track)
            val m = MediaMuxer(dst.path, format).also { muxer = it }
            val out = m.addTrack(trackFormat)
            m.start()
            val size = if (trackFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) trackFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
            val buffer = ByteBuffer.allocate(maxOf(size, 256 * 1024))
            val info = MediaCodec.BufferInfo()
            var samples = 0
            while (true) {
                buffer.clear()
                val n = extractor.readSampleData(buffer, 0)
                if (n < 0) break
                info.set(0, n, extractor.sampleTime.coerceAtLeast(0L), MediaCodec.BUFFER_FLAG_KEY_FRAME)
                m.writeSampleData(out, buffer, info)
                samples++
                extractor.advance()
            }
            m.stop()
            samples > 0 && dst.length() > 0
        } catch (_: Exception) {
            dst.delete()
            false
        } finally {
            runCatching { muxer?.release() }
            extractor.release()
        }
    }

    /** Saves [file] in the picked folder, or else in Music/Spotineil (in [folder] inside it, if given). */
    private fun publish(file: File, name: String, mime: String, title: String, artist: String, folder: String?): String {
        folderUri?.let { tree ->
            try {
                return DownloadFolder.write(context, Uri.parse(tree), folder, name) { out ->
                    file.inputStream().use { it.copyTo(out, 256 * 1024) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The folder is gone or access was taken back: save in the usual place instead.
            }
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, mediaStorePath(folder))
            if (title.isNotBlank()) put(MediaStore.Audio.Media.TITLE, title)
            if (artist.isNotBlank()) put(MediaStore.Audio.Media.ARTIST, artist)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("Could not create the file")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("Could not write the file")).use { out ->
                file.inputStream().use { it.copyTo(out, 256 * 1024) }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            // Files without tags (.m4a) would show the file name and "Unknown artist": set them here too.
            runCatching {
                resolver.update(
                    uri,
                    ContentValues().apply {
                        if (title.isNotBlank()) put(MediaStore.Audio.Media.TITLE, title)
                        if (artist.isNotBlank()) put(MediaStore.Audio.Media.ARTIST, artist)
                    },
                    null, null,
                )
            }
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        return resolver.query(uri, arrayOf(MediaStore.Audio.Media.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: name
    }

    private fun partFile(id: String) = File(dir, "$id.part")

    private fun mediaStorePath(folder: String?) =
        Environment.DIRECTORY_MUSIC + "/Spotineil" + (folder?.let { "/$it" } ?: "") + "/"

    /**
     * Once every song of an album or playlist is done (saved or failed), writes its playlist file
     * "<name>.m3u8" next to the songs, listing the saved ones in order.
     */
    private fun writePlaylistWhenComplete(folder: String) {
        val songs = _tasks.value.filter { it.folder == folder }
        if (songs.any { it.isActive || it.status == DownloadStatus.Paused }) return
        val saved = songs.filter { it.status == DownloadStatus.Done && it.fileName != null }.sortedBy { it.track ?: Int.MAX_VALUE }
        if (saved.isEmpty()) return
        val text = buildString {
            append("#EXTM3U\n")
            for (t in saved) {
                append("#EXTINF:-1,").append(listOf(t.artist, t.title).filter { it.isNotBlank() }.joinToString(" - ")).append('\n')
                append(t.fileName).append('\n')
            }
        }.toByteArray(Charsets.UTF_8)
        val name = "$folder.m3u8"
        runCatching {
            val tree = folderUri
            if (tree != null) {
                runCatching { DownloadFolder.write(context, Uri.parse(tree), folder, name, replace = true) { it.write(text) } }
                    .onSuccess { return }
            }
            writeMediaStorePlaylist(folder, name, text)
        }
    }

    private fun writeMediaStorePlaylist(folder: String, name: String, text: ByteArray) {
        val resolver = context.contentResolver
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val path = mediaStorePath(folder)
        // Replace the one written last time (the album was downloaded again).
        val existing = resolver.query(
            files,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(path, name),
            null,
        )?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(files, c.getLong(0)) else null }
        val uri = existing ?: resolver.insert(
            files,
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/x-mpegurl")
                put(MediaStore.MediaColumns.RELATIVE_PATH, path)
            },
        ) ?: return
        resolver.openOutputStream(uri, "wt")?.use { it.write(text) }
    }

    // ------------------------------------------------------------------------------- network

    private fun connectivity() = context.getSystemService(ConnectivityManager::class.java)

    private fun isOnline(): Boolean {
        val cm = connectivity() ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** True when the active network is Wi-Fi (not mobile data). */
    private fun isWifi(): Boolean {
        val cm = connectivity() ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    /** When the internet comes back, downloads that were waiting for it carry on. */
    private fun watchNetwork() {
        val cm = connectivity() ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
                    if (wifiOnly && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        // Left Wi-Fi: stop what is running, it will start again on Wi-Fi.
                        pauseForWifi()
                    } else {
                        resumeWaiting()
                    }
                }
            })
        }
    }

    private fun resumeWaiting() {
        val waiting = _tasks.value.any { it.status == DownloadStatus.WaitingForNetwork }
        if (waiting) {
            update { list -> list.map { if (it.status == DownloadStatus.WaitingForNetwork) it.copy(status = DownloadStatus.Queued) else it } }
        }
        // Always schedule: songs may be sitting at Queued with no slot or no Wi-Fi before now.
        schedule()
    }

    /** Marks queued songs as waiting, so the list says why nothing is downloading. */
    private fun holdForWifi() {
        if (_tasks.value.none { it.status == DownloadStatus.Queued }) return
        update { list ->
            list.map { if (it.status == DownloadStatus.Queued) it.copy(status = DownloadStatus.WaitingForNetwork) else it }
        }
    }

    /** Wi-Fi is gone and the setting says Wi-Fi only: stops downloads instead of using mobile data. */
    private fun pauseForWifi() {
        val running = _tasks.value.filter { it.status == DownloadStatus.Downloading }
        running.forEach { jobs[it.id]?.cancel() }
        jobs.keys.removeAll(running.map { it.id }.toSet())
        update { list ->
            list.map {
                if (it.status == DownloadStatus.Downloading || it.status == DownloadStatus.Queued) {
                    it.copy(status = DownloadStatus.WaitingForNetwork)
                } else {
                    it
                }
            }
        }
    }

    // ------------------------------------------------------------------------------- messages

    /** One message for everything that was saved (not one for each), and where it is. Null when nothing was. */
    private fun takeSavedMessage(): String? {
        val songs = savedSongs
        val videos = savedVideos
        savedSongs = 0
        savedVideos = 0
        val count = songs + videos
        if (count == 0) return null
        fun folder(picked: String?, usual: String) = picked?.let { DownloadFolder.displayPath(Uri.parse(it)) } ?: usual
        val where = listOfNotNull(
            folder(folderUri, "Music/Spotineil").takeIf { songs > 0 },
            folder(videoFolderUri, VIDEO_FOLDER).takeIf { videos > 0 },
        ).distinct().joinToString(" + ")
        val text = if (videos > 0) R.plurals.yt_download_done_files else R.plurals.yt_download_done_many
        return if (count == 1) context.getString(R.string.yt_download_done, lastSaved, where)
        else context.resources.getQuantityString(text, count, count, where)
    }

    /**
     * How much space saved downloads take on the device, grouped by folder. This opens a file
     * descriptor per download, so it must stay off the main thread.
     */
    suspend fun storageSummary(): com.spotineil.core.model.DownloadStorageSummary = withContext(Dispatchers.IO) {
        val done = _tasks.value.filter { it.status == DownloadStatus.Done && it.fileUri != null }
        val breakdown = mutableMapOf<String, Long>()
        var totalBytes = 0L
        done.forEach { task ->
            val size = task.fileUri?.let { uri -> runCatching { context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { it.statSize } ?: 0L }.getOrDefault(0L) } ?: 0L
            totalBytes += size
            val folder = task.folder ?: context.getString(R.string.yt_storage_other_folder)
            breakdown[folder] = breakdown.getOrDefault(folder, 0L) + size
        }
        com.spotineil.core.model.DownloadStorageSummary(
            totalBytes = totalBytes,
            songsCount = done.count { it.video == null },
            videosCount = done.count { it.video != null },
            folderBreakdown = breakdown,
        )
    }

    private fun canNotify(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @Volatile private var lastNotification = 0L
    @Volatile private var lastServiceStart = 0L

    /** Asks Android to keep this going when the app isn't on screen, as soon as it allows that. */
    private fun keepRunning() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastServiceStart != 0L && now - lastServiceStart < 5_000) return
        lastServiceStart = now
        DownloadService.start(context)
    }

    /** One notification for all downloads: how many are left and how far along they are. */
    private fun refreshNotification() {
        // One at a time: an older one must not bring back a notification that was just removed.
        synchronized(notifying) { updateNotification() }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun updateNotification() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val list = _tasks.value
        val active = list.filter { it.isActive }
        if (active.any { it.isWorking }) keepRunning()
        if (active.isEmpty()) {
            if (lastNotification != 0L) {
                lastNotification = 0L
                manager.cancel(NOTIFICATION_ID)
                val message = takeSavedMessage()
                if (message != null) toast(message)
                if (message != null && canNotify()) {
                    ensureChannel(manager)
                    manager.notify(
                        // Not the progress one: that goes away together with [DownloadService].
                        FINISHED_ID,
                        NotificationCompat.Builder(context, CHANNEL)
                            .setSmallIcon(android.R.drawable.stat_sys_download_done)
                            .setContentTitle(context.getString(R.string.yt_download_channel)).setContentText(message)
                            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                            .setAutoCancel(true)
                            .setContentIntent(openApp())
                            .build(),
                    )
                }
            }
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastNotification < 700 && lastNotification != 0L) return
        lastNotification = now
        if (!canNotify()) return
        manager.notify(NOTIFICATION_ID, progressNotification())
    }

    /** Shows the progress again after [DownloadService] took its notification away. */
    @android.annotation.SuppressLint("MissingPermission")
    internal fun showAgain() = synchronized(notifying) {
        if (_tasks.value.any { it.isActive } && canNotify()) {
            context.getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, progressNotification())
        }
    }

    private fun openApp(): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

    /** What is downloading or, when everything has arrived, how far converting is. */
    internal fun progressNotification(): Notification {
        context.getSystemService(NotificationManager::class.java)?.let(::ensureChannel)
        val active = _tasks.value.filter { it.isActive }
        val title = when (active.size) {
            0 -> context.getString(R.string.yt_download_channel)
            1 -> active.first().title
            else -> context.resources.getQuantityString(R.plurals.yt_downloading_many, active.size, active.size)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp())

        val finishing = active.filter { it.status == DownloadStatus.Converting }
        if (finishing.isNotEmpty() && active.none { it.status == DownloadStatus.Downloading }) {
            val now = finishing.firstOrNull { it.converted != null }
            val percent = ((now?.converted ?: 0f) * 100).toInt()
            return builder
                .setContentText(
                    if (now?.video?.format?.needsH264 == true) context.getString(R.string.yt_converting, percent)
                    else context.getString(R.string.yt_saving),
                )
                .setProgress(100, percent, now == null)
                .build()
        }

        val known = active.filter { it.totalBytes != null }
        val progress = if (known.isEmpty()) null else known.sumOf { it.bytesDone }.toFloat() / known.sumOf { it.totalBytes!! }
        // Same as the Downloads page: "45% • 3.1 MB of 6.9 MB • 1.2 MB/s" (all downloads together).
        fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(context, bytes)
        val speed = active.filter { it.status == DownloadStatus.Downloading }.sumOf { it.bytesPerSecond }
        val details = listOfNotNull(
            progress?.let { "${(it * 100).toInt()}%" },
            known.takeIf { it.isNotEmpty() }?.let {
                context.getString(R.string.yt_download_size, size(it.sumOf { t -> t.bytesDone }), size(it.sumOf { t -> t.totalBytes!! }))
            },
            speed.takeIf { it > 0 }?.let { context.getString(R.string.yt_download_speed, size(it)) },
        ).joinToString(" • ")
        return builder
            .setContentText(details.ifEmpty { context.getString(R.string.yt_download_channel) })
            .setProgress(100, ((progress ?: 0f) * 100).toInt(), progress == null)
            .build()
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.yt_download_channel), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private fun toast(text: String, long: Boolean = false) {
        main.post { Toast.makeText(context, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show() }
    }

    companion object {
        private const val CHANNEL = "downloads"
        internal const val NOTIFICATION_ID = 0x5D001
        private const val FINISHED_ID = 0x5D002
        private const val CHUNK_BYTES = 1L shl 20
        internal const val VIDEO_FOLDER = "Movies/Spotineil"
        private const val SPARE_BYTES = 100L shl 20

        /** The YouTube video id of [media], or null when it isn't a YouTube song. */
        fun videoId(media: PlayableMedia): String? = when {
            media.uri.startsWith("ytmusic:video:") -> media.uri.substringAfter("ytmusic:video:")
            media.mediaId.startsWith(YOUTUBE_MEDIA_PREFIX) -> media.mediaId.removePrefix(YOUTUBE_MEDIA_PREFIX)
            else -> null
        }?.takeIf { it.isNotBlank() && it.all { c -> c.isLetterOrDigit() || c == '-' || c == '_' } }

        /** A folder name for an album or playlist, without characters file names can't hold. */
        fun folderName(name: String): String =
            name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.').take(80).ifBlank { "Playlist" }

        /** "Artist - Title", without characters file names can't hold. */
        fun fileBaseName(title: String, artist: String, fallback: String): String =
            listOf(artist, title).filter { it.isNotBlank() }.joinToString(" - ")
                .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(120).ifBlank { fallback }
    }
}
