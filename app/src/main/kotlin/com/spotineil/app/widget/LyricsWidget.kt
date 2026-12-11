package com.spotineil.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.spotineil.app.R
import com.spotineil.core.data.repository.LyricsQuery
import com.spotineil.core.model.Lyrics

/**
 * The line being sung right now, with the song beside it. Synced lyrics only: without them (or
 * while nothing plays) the song itself stands in, so the widget never shows a stale line.
 * Refreshed by [WidgetUpdater] every few seconds while music plays; tapping opens the player.
 */
class LyricsWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        context.warmUpNowPlaying(artPx = 256)
        provideContent { GlanceTheme { LyricsContent(context, rememberNowPlaying(context, artPx = 256)) } }
    }
}

private val lyricStyle = TextStyle(color = Fg, fontSize = 17.sp, fontWeight = FontWeight.Bold)

@Composable
private fun LyricsContent(context: Context, now: NowPlaying) {
    val line = rememberLyricLine(context)
    Row(
        GlanceModifier.fillMaxSize()
            .background(CardBackground)
            .padding(12.dp)
            .clickable(context.openApp(if (now.hasTrack) WidgetLink.PLAYER else null)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(now.art, 72.dp)
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(now.title ?: context.getString(R.string.widget_nothing_playing), style = titleStyle, maxLines = 1)
            Text(now.artist ?: context.getString(R.string.widget_tap_to_play), style = subtitleStyle, maxLines = 1)
            Spacer(GlanceModifier.height(8.dp))
            Text(line ?: "♪", style = lyricStyle, maxLines = 2)
        }
    }
}

/** The synced lyric line for the track now playing, recomputed as the position moves. */
@Composable
private fun rememberLyricLine(context: Context): String? {
    val state by context.controller().state.collectAsState()
    val track = state.track
    val lyrics by produceState<Lyrics?>(
        null,
        track?.uri,
        track?.media?.mediaId,
        track?.lyricsDurationMs,
    ) {
        val t = track
        value = if (t == null || t.media?.isLive == true) {
            null
        } else {
            runCatching {
                context.entryPoint().lyrics().lyrics(
                    LyricsQuery(t.name, t.artists, t.media?.album, t.lyricsDurationMs),
                )
            }.getOrNull()
        }
    }
    val fetched = lyrics ?: return null
    if (!fetched.isSynced) return null
    val index = fetched.indexAt(state.estimatedPosition(System.currentTimeMillis()))
    return fetched.lines.getOrNull(index)?.text?.takeIf { it.isNotBlank() && it != "♪" }
}

class LyricsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LyricsWidget()
}
