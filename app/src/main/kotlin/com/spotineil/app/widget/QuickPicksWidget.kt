package com.spotineil.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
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
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.spotineil.app.R
import com.spotineil.core.model.PlayableMedia
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** "Quick picks": a few songs from Liked Songs (or the last played); tap one to play it. */
class QuickPicksWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = context.quickPicks(QUICK_LIMIT)
        coroutineScope {
            initial.map { s -> async { s.artworkUrl?.let { context.loadArtwork(it, COVER_PX) } } }.forEach { it.await() }
        }
        provideContent { GlanceTheme { QuickPicksContent(context, initial) } }
    }
}

private const val COVER_PX = 128
private val CELL_HEIGHT = 48.dp

@Composable
private fun QuickPicksContent(context: Context, initial: List<PlayableMedia>) {
    val songs = rememberQuickPicks(context, QUICK_LIMIT, initial)
    val covers by produceState(initialValue = songs.map { it.artworkUrl?.let { u -> cachedArtwork(u, COVER_PX) } }, songs) {
        value = coroutineScope {
            songs.map { s -> async { s.artworkUrl?.let { context.loadArtwork(it, COVER_PX) } } }.map { it.await() }
        }
    }
    val height = LocalSize.current.height
    val rows = ((height - 34.dp).value / CELL_HEIGHT.value).toInt().coerceIn(1, 3)
    Column(GlanceModifier.fillMaxSize().background(CardBackground).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(GlanceModifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                context.getString(R.string.widget_quick_picks_title),
                GlanceModifier.defaultWeight(),
                style = TextStyle(color = Fg, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Image(
                ImageProvider(R.drawable.ic_widget_liked),
                context.getString(R.string.widget_liked),
                GlanceModifier.size(20.dp).clickable(context.openApp(WidgetLink.LIKED)),
                colorFilter = androidx.glance.ColorFilter.tint(Sub),
            )
        }
        if (songs.isEmpty()) {
            Text(context.getString(R.string.widget_quick_picks_empty), style = subtitleStyle, modifier = GlanceModifier.padding(top = 6.dp))
        }
        songs.take(rows * 2).chunked(2).forEach { pair ->
            Row(GlanceModifier.fillMaxWidth().height(CELL_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
                pair.forEach { song ->
                    val index = songs.indexOf(song)
                    Row(
                        GlanceModifier.defaultWeight().clickable(
                            actionRunCallback<PlayQuickPickAction>(actionParametersOf(QuickId to song.mediaId)),
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(covers.getOrNull(index), 32.dp)
                        Spacer(GlanceModifier.width(8.dp))
                        Column(GlanceModifier.defaultWeight()) {
                            Text(song.title, style = titleStyle, maxLines = 1)
                            Text(song.artist, style = subtitleStyle, maxLines = 1)
                        }
                    }
                }
                if (pair.size == 1) Spacer(GlanceModifier.defaultWeight())
            }
        }
    }
}

class QuickPicksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickPicksWidget()
}
