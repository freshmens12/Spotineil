package com.spotineil.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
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

/**
 * The line being sung right now, with the song beside it and transport controls below.
 * Synced lyrics only: without them (or while nothing plays) a music note stands in, so the
 * widget never shows a stale line. Refreshed by [WidgetUpdater] every few seconds while music
 * plays; only the cover and texts open the player — the buttons work in place.
 */
class LyricsWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        context.warmUpNowPlaying(artPx = 256)
        provideContent { GlanceTheme { LyricsContent(context, rememberNowPlaying(context, artPx = 256)) } }
    }
}

private val lyricStyle = TextStyle(color = Fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)

@Composable
private fun LyricsContent(context: Context, now: NowPlaying) {
    // Only the cover and texts open the app; a clickable card would swallow the buttons.
    val open = context.openApp(if (now.hasTrack) WidgetLink.PLAYER else null)
    Row(
        GlanceModifier.fillMaxSize()
            .background(CardBackground)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(now.art, 72.dp, GlanceModifier.clickable(open))
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(
                now.title ?: context.getString(R.string.widget_nothing_playing),
                style = titleStyle,
                maxLines = 1,
                modifier = GlanceModifier.clickable(open),
            )
            Text(
                now.artist ?: context.getString(R.string.widget_tap_to_play),
                style = subtitleStyle,
                maxLines = 1,
                modifier = GlanceModifier.clickable(open),
            )
            Spacer(GlanceModifier.height(6.dp))
            Text(
                now.lyricLine ?: "♪",
                style = lyricStyle,
                maxLines = 1,
                modifier = GlanceModifier.clickable(open),
            )
            Spacer(GlanceModifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SeekButton("-10s", -10_000L, size = 32.dp)
                IconAction(
                    R.drawable.ic_widget_previous,
                    context.getString(R.string.widget_previous),
                    actionRunCallback<PreviousAction>(),
                    size = 32.dp,
                )
                PlayButton(context, now, size = 36.dp)
                IconAction(
                    R.drawable.ic_widget_next,
                    context.getString(R.string.widget_next),
                    actionRunCallback<NextAction>(),
                    size = 32.dp,
                )
                SeekButton("+10s", 10_000L, size = 32.dp)
            }
        }
    }
}

class LyricsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LyricsWidget()
}
