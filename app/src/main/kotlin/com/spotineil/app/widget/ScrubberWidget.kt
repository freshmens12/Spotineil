package com.spotineil.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.spotineil.app.R

/**
 * Medium "Now playing": the cover, the song, a progress bar you can follow, and the controls.
 */
class ScrubberWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        context.warmUpNowPlaying(artPx = 384)
        provideContent { GlanceTheme { ScrubberContent(context, rememberNowPlaying(context, artPx = 384)) } }
    }
}

private val timeStyle = TextStyle(color = Sub, fontSize = 11.sp)
private val lyricWidgetStyle = TextStyle(
    color = ColorProvider(Color(0xFF1ED760)),
    fontSize = 12.sp,
    fontWeight = FontWeight.Bold,
)

@Composable
private fun ScrubberContent(context: Context, now: NowPlaying) {
    val size = LocalSize.current
    val cover = if (size.height < 140.dp) 64.dp else 88.dp
    // Only the cover and the texts open the app. The card itself must not be clickable:
    // a clickable ancestor swallows the transport buttons' taps in RemoteViews.
    val open = context.openApp(if (now.hasTrack) WidgetLink.PLAYER else null)
    Row(
        GlanceModifier.fillMaxSize()
            .background(CardBackground)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(now.art, cover, GlanceModifier.clickable(open))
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
            now.lyricLine?.let { line ->
                Text(line, style = lyricWidgetStyle, maxLines = 1, modifier = GlanceModifier.clickable(open))
            }
            Spacer(GlanceModifier.height(4.dp))
            val done = now.progress.coerceIn(0f, 1f)
            // Tap-to-seek bar: ten zones, each jumping to its slice of the song. Home-screen
            // widgets get no drag events, so tapping a zone is the widget's seek gesture.
            Box(GlanceModifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.CenterStart) {
                Row(GlanceModifier.fillMaxWidth().height(4.dp)) {
                    repeat(SEEK_SEGMENTS) { segment ->
                        val filled = (segment + 0.5f) / SEEK_SEGMENTS < done
                        Box(
                            GlanceModifier
                                .defaultWeight()
                                .fillMaxHeight()
                                .background(
                                    ColorProvider(
                                        if (filled) Color(0xFF1ED760) else Color.White.copy(alpha = 0.22f),
                                    ),
                                )
                                .clickable(
                                    actionRunCallback<SeekToSegmentAction>(
                                        actionParametersOf(SeekSegment to segment),
                                    ),
                                ),
                        ) {}
                    }
                }
            }
            Spacer(GlanceModifier.height(4.dp))
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(clock(now.positionMs), style = timeStyle, modifier = GlanceModifier.defaultWeight())
                Text(clock(now.durationMs), style = timeStyle)
            }
            Spacer(GlanceModifier.height(4.dp))
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(GlanceModifier.defaultWeight())
                SeekButton("-10s", -10_000L)
                IconAction(
                    R.drawable.ic_widget_previous,
                    context.getString(R.string.widget_previous),
                    actionRunCallback<PreviousAction>(),
                    size = 36.dp,
                )
                PlayButton(context, now, size = 40.dp)
                IconAction(
                    R.drawable.ic_widget_next,
                    context.getString(R.string.widget_next),
                    actionRunCallback<NextAction>(),
                    size = 36.dp,
                )
                SeekButton("+10s", 10_000L)
                Spacer(GlanceModifier.defaultWeight())
            }
        }
    }
}

/** m:ss, like the seek bar in the app. */
private fun clock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

class ScrubberWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScrubberWidget()
}
