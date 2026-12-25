package com.spotineil.feature.discover.free.wrapped

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.spotineil.core.data.repository.ArtistStat
import com.spotineil.core.data.repository.ListeningSummary
import com.spotineil.core.data.repository.SongStat
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.theme.LocalReduceMotion
import com.spotineil.core.designsystem.theme.scaledSp
import com.spotineil.feature.discover.R
import kotlin.math.absoluteValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// -------------------------------------------------------------------------------------------
// Palette
// -------------------------------------------------------------------------------------------

/** One story card's background: a deep base plus two accents for the drifting blobs. */
private data class StoryTheme(val base: Color, val accentA: Color, val accentB: Color)

private val Themes = listOf(
    StoryTheme(Color(0xFF14062E), Color(0xFF7C3AED), Color(0xFFEC4899)),
    StoryTheme(Color(0xFF04232B), Color(0xFF06B6D4), Color(0xFF34D399)),
    StoryTheme(Color(0xFF2B0A18), Color(0xFFF43F5E), Color(0xFFFBBF24)),
    StoryTheme(Color(0xFF0B1030), Color(0xFF3B82F6), Color(0xFFA855F7)),
    StoryTheme(Color(0xFF2A1004), Color(0xFFF97316), Color(0xFFFACC15)),
    StoryTheme(Color(0xFF07251A), Color(0xFF10B981), Color(0xFF84CC16)),
    StoryTheme(Color(0xFF1A0730), Color(0xFF8B5CF6), Color(0xFFF472B6)),
)

/** How long one story card plays before it moves on. */
private const val PAGE_MILLIS = 5_200f

/** The cards of the story, in order. Only the ones that have data are shown. */
private enum class StoryCardKind { Intro, Minutes, Songs, TopSong, TopSongs, TopArtist, TopArtists, Outro }

// -------------------------------------------------------------------------------------------
// Story
// -------------------------------------------------------------------------------------------

/**
 * Full-screen, auto-playing story of the listening summary. Tap the right side for the next
 * card, the left side to go back, or pause with the button in the top bar.
 */
@Composable
fun WrappedStory(
    summary: ListeningSummary,
    periodLabel: String,
    onClose: () -> Unit,
    onShare: () -> Unit,
) {
    val cards = remember(summary) {
        StoryCardKind.entries.filter { c ->
            when (c) {
                StoryCardKind.Songs -> summary.songCount > 0
                StoryCardKind.TopSong -> summary.topSongs.isNotEmpty()
                StoryCardKind.TopSongs -> summary.topSongs.size > 1
                StoryCardKind.TopArtist -> summary.topArtists.isNotEmpty()
                StoryCardKind.TopArtists -> summary.topArtists.size > 1
                StoryCardKind.Intro, StoryCardKind.Minutes, StoryCardKind.Outro -> true
            }
        }
    }
    val pager = rememberPagerState(pageCount = { cards.size })
    val scope = rememberCoroutineScope()
    var paused by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var advancing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    // Every card starts its own bar from empty.
    LaunchedEffect(pager.currentPage) { progress = 0f }

    // The clock that fills the bar and turns the page. The turn itself runs in [scope]: this
    // effect restarts the moment currentPage changes, which happens halfway through the slide, and
    // a slide launched here would be cancelled there, leaving two cards on screen until a tap.
    LaunchedEffect(pager.currentPage, paused, finished, advancing) {
        if (paused || finished || advancing) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (progress < 1f) {
            val now = withFrameMillis { it }
            progress = (progress + (now - last) / PAGE_MILLIS).coerceAtMost(1f)
            last = now
        }
        if (pager.currentPage < cards.lastIndex) {
            val next = pager.currentPage + 1
            advancing = true
            scope.launch {
                // Also cleared when a swipe cancels the slide, so the clock does not stop for good.
                try {
                    pager.animateScrollToPage(next)
                } finally {
                    advancing = false
                }
            }
        } else {
            finished = true
        }
    }

    Box(Modifier.fillMaxSize().background(Themes[pager.currentPage % Themes.size].base)) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            // How far this card sits from the middle of the screen: drives the parallax.
            val away = ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
            StoryCard(
                kind = cards[page],
                theme = Themes[page % Themes.size],
                summary = summary,
                periodLabel = periodLabel,
                visible = pager.currentPage == page,
                away = away,
            )
        }

        // Tap zones. They sit under the top bar, so its buttons still take the touch.
        Row(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxHeight().weight(0.32f).clickable(
                    onClickLabel = stringResource(R.string.wrapped_previous),
                ) {
                    finished = false
                    progress = 0f
                    if (pager.currentPage > 0) scope.goTo(pager, pager.currentPage - 1)
                },
            )
            Box(
                Modifier.fillMaxHeight().weight(0.68f).clickable(
                    onClickLabel = stringResource(R.string.wrapped_next),
                ) {
                    if (pager.currentPage < cards.lastIndex) {
                        finished = false
                        progress = 0f
                        scope.goTo(pager, pager.currentPage + 1)
                    } else {
                        progress = 1f
                        finished = true
                    }
                },
            )
        }

        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            StoryProgress(cards.size, pager.currentPage, progress)
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    periodLabel,
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 12.dp).weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (finished) {
                    IconButton(onClick = {
                        finished = false
                        progress = 0f
                        scope.goTo(pager, 0)
                    }) {
                        Icon(Icons.Rounded.Replay, stringResource(R.string.wrapped_replay), tint = Color.White)
                    }
                } else {
                    IconButton(onClick = { paused = !paused }) {
                        Icon(
                            if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            stringResource(if (paused) R.string.wrapped_resume else R.string.wrapped_pause),
                            tint = Color.White,
                        )
                    }
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, stringResource(R.string.wrapped_share), tint = Color.White)
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.wrapped_close), tint = Color.White)
                }
            }
        }

        // The outro's share button lives above the tap zones: inside the card the zones would take
        // the tap and turn the page instead of opening the share sheet.
        val onOutro = cards.getOrNull(pager.currentPage) == StoryCardKind.Outro
        val shareShown by animateFloatAsState(
            if (onOutro) 1f else 0f,
            if (LocalReduceMotion.current) snap() else tween(280),
            label = "shareShown",
        )
        if (shareShown > 0.01f) {
            Button(
                onClick = onShare,
                enabled = onOutro,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 32.dp)
                    .fillMaxWidth()
                    .graphicsLayer { alpha = shareShown },
            ) {
                Icon(Icons.Rounded.Share, null, Modifier.size(18.dp))
                Text(stringResource(R.string.wrapped_share), Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun CoroutineScope.goTo(pager: PagerState, page: Int) {
    launch { pager.animateScrollToPage(page) }
}

/** The segmented bar at the top: cards already seen, the one playing, and the ones to come. */
@Composable
private fun StoryProgress(count: Int, current: Int, progress: Float) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(count) { i ->
            val fill = when {
                i < current -> 1f
                i == current -> progress
                else -> 0f
            }
            Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f))) {
                Box(Modifier.fillMaxWidth(fill).fillMaxHeight().clip(CircleShape).background(Color.White))
            }
        }
    }
}

/** One card's background: the base colour plus two slowly drifting blobs of light. */
@Composable
private fun StoryBackdrop(theme: StoryTheme, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    var t = 0.5f
    if (!reduce) {
        val drift = rememberInfiniteTransition(label = "blobs")
        val animated by drift.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Reverse),
            label = "drift",
        )
        t = animated
    }
    Box(modifier.background(theme.base)) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    colors = listOf(theme.accentA.copy(alpha = 0.72f), Color.Transparent),
                    center = Offset(lerp(120f, 760f, t), lerp(360f, 160f, t)),
                    radius = 900f,
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    colors = listOf(theme.accentB.copy(alpha = 0.62f), Color.Transparent),
                    center = Offset(lerp(820f, 180f, t), lerp(1500f, 1180f, t)),
                    radius = 820f,
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, theme.base.copy(alpha = 0.55f)))),
        )
    }
}

@Composable
private fun StoryCard(
    kind: StoryCardKind,
    theme: StoryTheme,
    summary: ListeningSummary,
    periodLabel: String,
    visible: Boolean,
    away: Float,
) {
    val reduce = LocalReduceMotion.current
    Box(Modifier.fillMaxSize()) {
        StoryBackdrop(theme, Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                .padding(start = 28.dp, end = 28.dp, top = 72.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            // Parallax: the content slides a little slower than the page itself, and fades out.
            Box(
                Modifier.fillMaxWidth().graphicsLayer {
                    if (!reduce) {
                        translationX = -away * 90f
                        alpha = (1f - away.absoluteValue * 0.6f).coerceIn(0f, 1f)
                    }
                },
            ) {
                when (kind) {
                    StoryCardKind.Intro -> IntroCard(periodLabel, visible)
                    StoryCardKind.Minutes -> MinutesCard(summary.minutes, visible)
                    StoryCardKind.Songs -> SongsCard(summary.songCount, visible)
                    StoryCardKind.TopSong -> summary.topSongs.firstOrNull()?.let { TopSongCard(it, visible) }
                    StoryCardKind.TopSongs -> TopFiveSongsCard(summary.topSongs, visible)
                    StoryCardKind.TopArtist -> summary.topArtists.firstOrNull()?.let { TopArtistCard(it, visible) }
                    StoryCardKind.TopArtists -> TopFiveArtistsCard(summary.topArtists, visible)
                    StoryCardKind.Outro -> OutroCard(summary, visible)
                }
            }
        }
    }
}

// -------------------------------------------------------------------------------------------
// The cards
// -------------------------------------------------------------------------------------------

@Composable
private fun IntroCard(periodLabel: String, visible: Boolean) {
    val scale by animateFloatAsState(if (visible || LocalReduceMotion.current) 1f else 0.82f, tween(700, easing = FastOutSlowInEasing), label = "introScale")
    Column {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(28.dp))
        Huge(stringResource(R.string.wrapped_story_intro_title), scale)
        Spacer(Modifier.height(12.dp))
        Lead(stringResource(R.string.wrapped_story_intro_sub, periodLabel))
        Spacer(Modifier.height(24.dp))
        Hint(stringResource(R.string.wrapped_story_tap_hint))
    }
}

@Composable
private fun MinutesCard(minutes: Long, visible: Boolean) {
    val shown by animateIntAsState(
        targetValue = if (visible || LocalReduceMotion.current) minutes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else 0,
        animationSpec = tween(1_500, easing = FastOutSlowInEasing),
        label = "minutes",
    )
    Column {
        Label(stringResource(R.string.wrapped_minutes_label))
        Spacer(Modifier.height(8.dp))
        Counter("%,d".format(shown))
        Spacer(Modifier.height(6.dp))
        Lead(stringResource(R.string.wrapped_story_minutes_sub, "%.1f".format(minutes / 60f)))
    }
}

@Composable
private fun SongsCard(songCount: Int, visible: Boolean) {
    val shown by animateIntAsState(
        targetValue = if (visible || LocalReduceMotion.current) songCount else 0,
        animationSpec = tween(1_300, easing = FastOutSlowInEasing),
        label = "songs",
    )
    Column {
        Label(stringResource(R.string.wrapped_story_songs_title))
        Spacer(Modifier.height(8.dp))
        Counter("%,d".format(shown))
        Spacer(Modifier.height(6.dp))
        Lead(stringResource(R.string.wrapped_story_songs_unit))
    }
}

@Composable
private fun TopSongCard(top: SongStat, visible: Boolean) {
    val scale by animateFloatAsState(if (visible || LocalReduceMotion.current) 1f else 0.78f, tween(800, easing = FastOutSlowInEasing), label = "coverScale")
    Column {
        Label(stringResource(R.string.wrapped_story_top_song))
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            CoverImage(
                top.media.artworkUrl,
                null,
                Modifier.fillMaxWidth(0.82f).aspectRatio(1f).graphicsLayer { scaleX = scale; scaleY = scale },
                shape = RoundedCornerShape(20.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        Big(top.media.title)
        Spacer(Modifier.height(6.dp))
        Lead(top.media.artist)
        Spacer(Modifier.height(10.dp))
        Hint(playsText(top.plays))
    }
}

@Composable
private fun TopFiveSongsCard(songs: List<SongStat>, visible: Boolean) {
    Column {
        Label(stringResource(R.string.wrapped_story_top_songs_title))
        Spacer(Modifier.height(20.dp))
        songs.take(5).forEachIndexed { i, s ->
            Reveal(visible, i) {
                StoryRankRow(
                    rank = i + 1,
                    image = s.media.artworkUrl,
                    title = s.media.title,
                    subtitle = s.media.artist,
                    circle = false,
                )
            }
        }
    }
}

@Composable
private fun TopArtistCard(artist: ArtistStat, visible: Boolean) {
    val scale by animateFloatAsState(if (visible || LocalReduceMotion.current) 1f else 0.7f, tween(850, easing = FastOutSlowInEasing), label = "artistScale")
    Column {
        Label(stringResource(R.string.wrapped_story_top_artist))
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            CoverImage(
                artist.artworkUrl,
                null,
                Modifier.fillMaxWidth(0.7f).aspectRatio(1f).graphicsLayer { scaleX = scale; scaleY = scale },
                shape = CircleShape,
            )
        }
        Spacer(Modifier.height(26.dp))
        Big(artist.name)
        Spacer(Modifier.height(10.dp))
        Hint(playsText(artist.plays))
    }
}

@Composable
private fun TopFiveArtistsCard(artists: List<ArtistStat>, visible: Boolean) {
    Column {
        Label(stringResource(R.string.wrapped_story_top_artists_title))
        Spacer(Modifier.height(20.dp))
        artists.take(5).forEachIndexed { i, a ->
            Reveal(visible, i) {
                StoryRankRow(
                    rank = i + 1,
                    image = a.artworkUrl,
                    title = a.name,
                    subtitle = playsText(a.plays),
                    circle = true,
                )
            }
        }
    }
}

@Composable
private fun OutroCard(summary: ListeningSummary, visible: Boolean) {
    val scale by animateFloatAsState(if (visible || LocalReduceMotion.current) 1f else 0.85f, tween(700, easing = FastOutSlowInEasing), label = "outroScale")
    Column {
        Huge(stringResource(R.string.wrapped_story_outro_title), scale)
        Spacer(Modifier.height(14.dp))
        Lead(stringResource(R.string.wrapped_story_outro_sub))
        Spacer(Modifier.height(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutroStat("%,d".format(summary.minutes), stringResource(R.string.wrapped_minutes_label))
            OutroStat("%,d".format(summary.songCount), stringResource(R.string.wrapped_story_songs_unit))
        }
    }
}

@Composable
private fun OutroStat(value: String, label: String) {
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.16f))
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        // over artwork, always light
        Text(value, color = Color.White, fontSize = scaledSp(30.sp), fontWeight = FontWeight.Black, maxLines = 1)
        Text(label, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

// -------------------------------------------------------------------------------------------
// Small shared pieces
// -------------------------------------------------------------------------------------------

@Composable
private fun StoryRankRow(rank: Int, image: String?, title: String, subtitle: String, circle: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$rank",
            color = Color.White.copy(alpha = 0.55f),
            fontSize = scaledSp(28.sp),
            fontWeight = FontWeight.Black,
            modifier = Modifier.width(40.dp),
        )
        CoverImage(image, null, Modifier.size(52.dp), shape = if (circle) CircleShape else RoundedCornerShape(8.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(
                title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Fades and lifts [content] in, one step later for each [index]. */
@Composable
private fun Reveal(visible: Boolean, index: Int, content: @Composable () -> Unit) {
    val reduce = LocalReduceMotion.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(visible, reduce) {
        if (!visible) {
            shown = false
        } else if (reduce) {
            shown = true
        } else {
            delay(120L * index)
            shown = true
        }
    }
    val alpha by animateFloatAsState(if (shown || reduce) 1f else 0f, tween(420), label = "revealAlpha")
    val lift by animateFloatAsState(if (shown || reduce) 0f else 34f, tween(480, easing = FastOutSlowInEasing), label = "revealLift")
    Box(
        Modifier.graphicsLayer {
            this.alpha = alpha
            translationY = lift
        },
    ) {
        content()
    }
}

@Composable
private fun Huge(text: String, scale: Float) {
    Text(
        text,
        color = Color.White,
        fontSize = scaledSp(44.sp),
        lineHeight = scaledSp(50.sp),
        fontWeight = FontWeight.Black,
        modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
    )
}

@Composable
private fun Big(text: String) {
    Text(text, color = Color.White, fontSize = scaledSp(32.sp), lineHeight = scaledSp(38.sp), fontWeight = FontWeight.Black, maxLines = 3, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Counter(text: String) {
    Text(text, color = Color.White, fontSize = scaledSp(72.sp), lineHeight = scaledSp(78.sp), fontWeight = FontWeight.Black, maxLines = 1)
}

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), color = Color.White.copy(alpha = 0.78f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
}

@Composable
private fun Lead(text: String) {
    Text(text, color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Hint(text: String) {
    Text(text, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun playsText(plays: Int): String =
    LocalContext.current.resources.getQuantityString(R.plurals.wrapped_plays, plays, plays)

// -------------------------------------------------------------------------------------------
// Recap (the screen the story opens from)
// -------------------------------------------------------------------------------------------

/** The scrollable recap: a hero card that starts the story, then the full top lists. */
@Composable
fun WrappedRecap(
    summary: ListeningSummary,
    periodLabel: String,
    bottomPadding: Dp,
    onPlayStory: () -> Unit,
    onArtist: (ArtistStat) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
        item(key = "hero") { HeroCard(summary, periodLabel, onPlayStory) }
        if (summary.topSongs.isNotEmpty()) {
            item(key = "songsH") { RecapTitle(stringResource(R.string.wrapped_top_songs)) }
            itemsIndexed(summary.topSongs, key = { _, s -> "ws" + s.media.mediaId }) { i, s ->
                RecapRow(
                    rank = i + 1,
                    image = s.media.artworkUrl,
                    title = s.media.title,
                    subtitle = "${s.media.artist} • ${playsText(s.plays)}",
                    circle = false,
                )
            }
        }
        if (summary.topArtists.isNotEmpty()) {
            item(key = "artistsH") { RecapTitle(stringResource(R.string.wrapped_top_artists)) }
            itemsIndexed(summary.topArtists, key = { _, a -> "wa" + a.name }) { i, a ->
                Box(Modifier.clickable { onArtist(a) }) {
                    RecapRow(i + 1, a.artworkUrl, a.name, playsText(a.plays), circle = true)
                }
            }
        }
    }
}

@Composable
private fun HeroCard(summary: ListeningSummary, periodLabel: String, onPlayStory: () -> Unit) {
    Box(
        Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .clickable(onClickLabel = stringResource(R.string.wrapped_play_story), onClick = onPlayStory),
    ) {
        StoryBackdrop(Themes[0], Modifier.matchParentSize())
        Column(Modifier.padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text(
                    periodLabel,
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text("%,d".format(summary.minutes), color = Color.White, fontSize = scaledSp(64.sp), lineHeight = scaledSp(68.sp), fontWeight = FontWeight.Black, maxLines = 1)
            Text(stringResource(R.string.wrapped_minutes_label), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleMedium)
            summary.topArtists.firstOrNull()?.let {
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.wrapped_top_artist_is, it.name),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onPlayStory,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                Text(stringResource(R.string.wrapped_play_story), Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun RecapTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun RecapRow(rank: Int, image: String?, title: String, subtitle: String, circle: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$rank",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
            color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(32.dp),
        )
        CoverImage(image, null, Modifier.size(52.dp), shape = if (circle) CircleShape else RoundedCornerShape(8.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
