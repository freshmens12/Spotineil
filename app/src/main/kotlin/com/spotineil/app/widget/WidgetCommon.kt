package com.spotineil.app.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.spotineil.app.MainActivity
import com.spotineil.app.R
import com.spotineil.core.data.repository.LyricsQuery
import com.spotineil.core.data.repository.RecentsRepository
import com.spotineil.core.model.Lyrics
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.RecentItem
import com.spotineil.core.model.toPlayable
import com.spotineil.core.model.toYouTubeVideo
import com.spotineil.core.model.youtubeVideoId
import com.spotineil.core.common.BanGate
import com.spotineil.core.player.PlaybackController
import com.spotineil.core.player.local.PartyGate
import com.spotineil.feature.discover.free.FreePlayer
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

// ---- Look: the same dark card and green accent as the app ----

internal val Fg = ColorProvider(Color.White)
internal val Sub = ColorProvider(Color(0xFFB3B3B3))
internal val Black = ColorProvider(Color.Black)

internal val CardBackground get() = ImageProvider(R.drawable.bg_widget_card)

internal val titleStyle = TextStyle(color = Fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
internal val subtitleStyle = TextStyle(color = Sub, fontSize = 12.sp)

// ---- Access to the app's singletons from a widget ----

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun playbackController(): PlaybackController
    fun freePlayer(): FreePlayer
    fun recents(): RecentsRepository
    fun liked(): com.spotineil.core.data.repository.LikedMediaRepository
    fun userPlaylists(): com.spotineil.core.data.repository.UserPlaylistRepository
    fun lyrics(): com.spotineil.core.data.repository.LyricsRepository
}

internal fun Context.entryPoint(): WidgetEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, WidgetEntryPoint::class.java)

internal fun Context.controller(): PlaybackController = entryPoint().playbackController()

// ---- Opening the app on a given screen ----

/** Screens a widget can open. MainActivity reads them from [EXTRA_OPEN]. */
object WidgetLink {
    const val EXTRA_OPEN = "com.spotineil.app.OPEN"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val LIKED = "liked"
    const val HISTORY = "history"
    const val DOWNLOADS = "downloads"
    const val WRAPPED = "wrapped"

    /** Play Liked Songs shuffled (app shortcut); an empty Liked Songs opens that screen instead. */
    const val SHUFFLE_LIKED = "shuffle_liked"
    /** Open the player and ask it to start party mode (Quick Settings tile). */
    const val PARTY_MODE = "party_mode"
    const val PLAYER = "player"

    /** Open the full-screen player of the mini player (for songs that are not on the YouTube screen). */
    const val EXPAND = "expand"

    /** Play what was playing last (the saved session), then show the player. */
    const val RESUME = "resume"
}

/** Opens Spotineil on [destination] (null = just open it). */
internal fun Context.openApp(destination: String? = null): Action {
    val intent = Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        if (destination != null) {
            putExtra(WidgetLink.EXTRA_OPEN, destination)
            // Different data keeps the system from merging the buttons of one widget into one PendingIntent.
            data = Uri.parse("spotineil://widget/$destination")
        }
    }
    return actionStartActivity(intent)
}

// ---- What is playing ----

internal class NowPlaying(
    val title: String?,
    val artist: String?,
    val isPlaying: Boolean,
    val art: Bitmap?,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    /** The synced lyric line being sung right now, when the song has synced lyrics. */
    val lyricLine: String? = null,
) {
    val hasTrack get() = title != null

    /** How far into the song, 0..1. */
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/**
 * What is playing, read inside the widget's composition. A widget that was just tapped keeps a live
 * session, and Glance does not call provideGlance again for it: reading the state here is what makes it
 * redraw when the song or play / pause changes.
 */
@Composable
internal fun rememberNowPlaying(context: Context, artPx: Int): NowPlaying {
    val state by context.controller().state.collectAsState()
    val url = state.track?.imageUrl
    val art by produceState(initialValue = url?.let { artCache.get(cacheKey(it, artPx)) }, url) {
        value = url?.let { context.loadArtwork(it, artPx) }
    }
    val track = state.track
    val duration = track?.durationMs ?: 0L
    val position = if (duration > 0) state.estimatedPosition(System.currentTimeMillis()) else 0L
    val lyrics by produceState<Lyrics?>(
        null,
        track?.uri,
        track?.media?.mediaId,
        track?.lyricsDurationMs,
    ) {
        val t = track
        value = if (t == null || t.media?.isLive == true || t.media?.isEpisode == true) {
            null
        } else {
            runCatching {
                context.entryPoint().lyrics().lyrics(
                    LyricsQuery(t.name, t.artists, t.media?.album, t.lyricsDurationMs, t.media?.youtubeVideoId),
                )
            }.getOrNull()
        }
    }
    val lyricLine = lyrics?.takeIf { it.isSynced }?.let { fetched ->
        val index = fetched.indexAt(position)
        fetched.lines.getOrNull(index)?.text?.takeIf { it.isNotBlank() && it != "♪" }
    }
    return NowPlaying(track?.name, track?.artists, state.isPlaying, art, position, duration, lyricLine)
}

/** Loads the cover of the current song into the cache, so the widget's first picture already has it. */
internal suspend fun Context.warmUpNowPlaying(artPx: Int) {
    controller().state.value.track?.imageUrl?.let { loadArtwork(it, artPx) }
}

private val artCache = LruCache<String, Bitmap>(24)
private fun cacheKey(url: String, px: Int) = "$url@$px"

/** The cover as a bitmap with rounded corners (widgets can't clip images themselves on older Android). */
internal suspend fun Context.loadArtwork(url: String, px: Int, rounding: Float = 0.12f): Bitmap? {
    artCache.get(cacheKey(url, px))?.let { return it }
    return runCatching {
        val request = ImageRequest.Builder(this).data(url).size(px).allowHardware(false).build()
        val bitmap = (imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap(px, px)?.rounded(rounding)
        bitmap?.also { artCache.put(cacheKey(url, px), it) }
    }.getOrNull()
}

private fun Bitmap.rounded(fraction: Float): Bitmap {
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), width * fraction, height * fraction, paint)
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    canvas.drawBitmap(this, 0f, 0f, paint)
    return out
}

/** The last songs played, newest first (the same list as History), updated as songs are played. */
internal fun Context.recentSongsFlow(limit: Int): Flow<List<PlayableMedia>> =
    entryPoint().recents().recent(limit * 3).map { items ->
        items.filterIsInstance<RecentItem.Song>()
            .map { m -> m.media.toYouTubeVideo()?.toPlayable() ?: m.media }
            .take(limit)
    }

internal suspend fun Context.recentSongs(limit: Int): List<PlayableMedia> = recentSongsFlow(limit).first()

/** "Quick picks": your Liked Songs first, the last songs played when nothing is liked yet. */
internal suspend fun Context.quickPicks(limit: Int): List<PlayableMedia> {
    val liked = runCatching { entryPoint().liked().liked.first() }.getOrDefault(emptyList())
    return liked.take(limit).ifEmpty { recentSongs(limit) }
}

/** The same list as [quickPicks], kept up to date while the widget is on screen. */
@Composable
internal fun rememberQuickPicks(context: Context, limit: Int, initial: List<PlayableMedia> = emptyList()): List<PlayableMedia> {
    val liked by context.entryPoint().liked().liked.collectAsState(emptyList())
    val recent by context.recentSongsFlow(limit).collectAsState(emptyList())
    val picks = liked.take(limit).ifEmpty { recent }
    return (picks.ifEmpty { initial }).take(limit)
}

/** A cover that was loaded before (null if not yet). */
internal fun cachedArtwork(url: String, px: Int): Bitmap? = artCache.get(cacheKey(url, px))

// ---- Pieces shared by the widgets ----

@Composable
internal fun Cover(art: Bitmap?, size: Dp, modifier: GlanceModifier = GlanceModifier) {
    Image(
        provider = if (art != null) ImageProvider(art) else ImageProvider(R.drawable.ic_spotineil_mark),
        contentDescription = null,
        modifier = modifier.size(size),
    )
}

/** A plain icon button (previous / next). The whole [size] is the touch target. */
@Composable
internal fun IconAction(icon: Int, description: String, action: Action, size: Dp = 40.dp) {
    Image(
        provider = ImageProvider(icon),
        contentDescription = description,
        modifier = GlanceModifier.size(size).clickable(action).padding(8.dp),
    )
}

/** Zones of the scrubber widget's tap-to-seek bar (true dragging isn't reported to widgets). */
internal const val SEEK_SEGMENTS = 10

/** A round −10s / +10s button: seek backwards or forwards by a fixed step, in place. */
@Composable
internal fun SeekButton(label: String, deltaMs: Long, size: Dp = 36.dp) {
    Box(
        modifier = GlanceModifier.size(size)
            .background(ImageProvider(R.drawable.bg_widget_circle_dark))
            .clickable(actionRunCallback<SeekByAction>(actionParametersOf(SeekDeltaMs to deltaMs))),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = TextStyle(color = Fg, fontSize = 11.sp, fontWeight = FontWeight.Bold))
    }
}

/** The big green play / pause button. With nothing playing it opens the app and continues the last session. */
@Composable
internal fun PlayButton(context: Context, now: NowPlaying, size: Dp = 44.dp) {
    val action = if (now.hasTrack) actionRunCallback<TogglePlayAction>() else context.openApp(WidgetLink.RESUME)
    Box(
        modifier = GlanceModifier.size(size).background(ImageProvider(R.drawable.bg_widget_circle_green)).clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(if (now.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play),
            contentDescription = context.getString(R.string.widget_play_pause),
            modifier = GlanceModifier.size(size * 0.55f),
            colorFilter = ColorFilter.tint(Black),
        )
    }
}

// ---- Button actions (they run in the app's process, which keeps playing in the background) ----

/**
 * While party mode is locked, widget buttons must not drive the music: open the app instead,
 * where the lock button asks for the passcode. (The session player refuses the commands too;
 * this keeps a widget song tap from replacing the queue and then going nowhere.)
 */
/** While banned, widget buttons only open the app (which shows the lock screen). */
internal fun Context.openAppWhileBanned() {
    startActivity(
        Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        },
    )
}

internal fun Context.openAppForPartyLock() {
    startActivity(
        Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(WidgetLink.EXTRA_OPEN, WidgetLink.PLAYER)
            data = Uri.parse("spotineil://widget/${WidgetLink.PLAYER}")
        },
    )
}

/** Redraws every transport widget after a tap, so the icon flips even in a cold process. */
internal suspend fun Context.updateTransportWidgets() {
    runCatching { NowPlayingWidget().updateAll(this) }
    runCatching { PlayerWidget().updateAll(this) }
    runCatching { MiniWidget().updateAll(this) }
    runCatching { ScrubberWidget().updateAll(this) }
    runCatching { LyricsWidget().updateAll(this) }
}

/** True when a transport tap may drive the music; banned/locked taps open the app instead. */
internal suspend fun Context.transportAllowed(): Boolean = when {
    BanGate.banned.value -> {
        openAppWhileBanned()
        false
    }
    PartyGate.locked.value -> {
        openAppForPartyLock()
        false
    }
    else -> true
}

/** A tap on one zone of the scrubber bar: jump to that fraction of the song. */
class SeekToSegmentAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        if (!context.transportAllowed()) return
        val segment = parameters[SeekSegment] ?: return
        val controller = context.controller()
        val duration = controller.state.value.track?.durationMs ?: 0L
        if (duration <= 0) return
        val fraction = (segment.coerceIn(0, SEEK_SEGMENTS - 1) + 0.5f) / SEEK_SEGMENTS
        controller.seekTo((duration * fraction).toLong())
        context.updateTransportWidgets()
    }
}

/** A −10s / +10s button: nudge the position by a fixed step. */
class SeekByAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        if (!context.transportAllowed()) return
        val delta = parameters[SeekDeltaMs] ?: return
        val controller = context.controller()
        val state = controller.state.value
        val duration = state.track?.durationMs ?: 0L
        val position = state.estimatedPosition(System.currentTimeMillis())
        val target = if (duration > 0) {
            (position + delta).coerceIn(0, duration)
        } else {
            (position + delta).coerceAtLeast(0)
        }
        controller.seekTo(target)
        context.updateTransportWidgets()
    }
}

internal val SeekSegment = ActionParameters.Key<Int>("seek_segment")
internal val SeekDeltaMs = ActionParameters.Key<Long>("seek_delta_ms")

class TogglePlayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        when {
            BanGate.banned.value -> context.openAppWhileBanned()
            PartyGate.locked.value -> context.openAppForPartyLock()
            else -> {
                context.controller().togglePlayPause()
                context.updateTransportWidgets()
            }
        }
    }
}

class NextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        when {
            BanGate.banned.value -> context.openAppWhileBanned()
            PartyGate.locked.value -> context.openAppForPartyLock()
            else -> {
                context.controller().next()
                context.updateTransportWidgets()
            }
        }
    }
}

class PreviousAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        when {
            BanGate.banned.value -> context.openAppWhileBanned()
            PartyGate.locked.value -> context.openAppForPartyLock()
            else -> {
                context.controller().previous()
                context.updateTransportWidgets()
            }
        }
    }
}

/** A row of the "Recently played" widget: plays that song and the ones after it. */
class PlayRecentAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        if (BanGate.banned.value) {
            context.openAppWhileBanned()
            return
        }
        if (PartyGate.locked.value) {
            context.openAppForPartyLock()
            return
        }
        val index = parameters[RecentIndex] ?: return
        context.entryPoint().freePlayer().playMixed(context.recentSongs(RECENT_LIMIT), index)
        context.updateTransportWidgets()
    }
}

internal val RecentIndex = ActionParameters.Key<Int>("recent_index")
internal const val RECENT_LIMIT = 8

/** A tile of the "Quick picks" widget: plays that song and the ones after it. */
class PlayQuickPickAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        if (BanGate.banned.value) {
            context.openAppWhileBanned()
            return
        }
        if (PartyGate.locked.value) {
            context.openAppForPartyLock()
            return
        }
        val id = parameters[QuickId] ?: return
        // Find the tapped song by id: the list may have moved since the widget was drawn (a song
        // liked or played in the meantime), and by position the tap would play its neighbour.
        val picks = context.quickPicks(QUICK_LIMIT)
        val index = picks.indexOfFirst { it.mediaId == id }
        if (index >= 0) context.entryPoint().freePlayer().playMixed(picks, index)
        context.updateTransportWidgets()
    }
}

internal val QuickId = ActionParameters.Key<String>("quick_pick_id")
internal const val QUICK_LIMIT = 6
