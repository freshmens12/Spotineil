@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.spotineil.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Download
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.spotineil.core.designsystem.component.MessageState
import com.spotineil.core.model.LyricLine
import com.spotineil.core.model.Lyrics
import kotlin.math.roundToLong

/**
 * Lyrics from LRCLIB. Synced lyrics auto-scroll and highlight the current line; tapping a
 * line seeks to it. Auto-scroll pauses briefly while the user scrolls manually.
 */
@Composable
fun LyricsPanel(
    state: LyricsUiState,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** Long press on a line: share it as a picture. */
    onShareLine: ((String) -> Unit)? = null,
    /** Opens the full-screen karaoke view. */
    onKaraoke: (() -> Unit)? = null,
    translation: TranslationState = TranslationState.Off,
    /** Turns the translation under each line on or off. */
    onTranslate: (() -> Unit)? = null,
    /** Saves the lyrics as a file. */
    onDownload: ((com.spotineil.core.model.Lyrics) -> Unit)? = null,
    /** This song's manual sync shift in ms (positive shows lines later). */
    offsetMs: Long = 0,
    /** Saves a new sync shift for this song. Null hides the sync button. */
    onOffsetChange: ((Long) -> Unit)? = null,
    /** Saves one line into the personal collection. Null keeps long-press as share-only. */
    onSaveLine: ((LyricLine) -> Unit)? = null,
    /** Opens the saved-lines collection sheet. Null hides its button. */
    onShowSavedLines: (() -> Unit)? = null,
    /** The panel's look (Settings → Appearance → Lyrics appearance). */
    appearance: com.spotineil.core.model.LyricsAppearance = com.spotineil.core.model.LyricsAppearance(),
) {
    // The chosen backdrop behind the words (Default keeps the player's artwork backdrop).
    val backdrop = when (appearance.background) {
        com.spotineil.core.model.LyricsBackground.Default -> Modifier
        com.spotineil.core.model.LyricsBackground.Solid ->
            Modifier.background(MaterialTheme.colorScheme.surface)
        com.spotineil.core.model.LyricsBackground.Dark ->
            Modifier.background(androidx.compose.ui.graphics.Color(0xFF0A0A0A))
        com.spotineil.core.model.LyricsBackground.Gradient -> Modifier.background(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surface),
            ),
        )
        com.spotineil.core.model.LyricsBackground.Accent ->
            Modifier.background(MaterialTheme.colorScheme.primary)
    }
    Box(modifier.then(backdrop).fillMaxSize().testTag("lyrics_panel"), contentAlignment = Alignment.Center) {
        when (state) {
            LyricsUiState.Idle -> Unit
            LyricsUiState.Loading -> CircularProgressIndicator()
            LyricsUiState.NotAvailable -> MessageState(Icons.Rounded.MusicOff, stringResource(R.string.player_lyrics_unavailable), null)
            is LyricsUiState.Loaded -> {
                val lyrics = state.lyrics
                if (lyrics.isInstrumental) {
                    MessageState(Icons.Rounded.Piano, stringResource(R.string.player_lyrics_instrumental), null)
                } else {
                    LyricsList(
                        lyrics,
                        positionMs,
                        onSeek,
                        onShareLine,
                        (translation as? TranslationState.Shown)?.lines,
                        offsetMs = offsetMs,
                        onSaveLine = onSaveLine,
                        appearance = appearance,
                    )
                }
            }
        }

        // The buttons stay on screen even when a song has no lyrics. Each one then says why it
        // cannot work, instead of disappearing from the panel.
        if (state != LyricsUiState.Idle) {
            val lyrics = (state as? LyricsUiState.Loaded)?.lyrics?.takeUnless { it.isInstrumental }
            val context = androidx.compose.ui.platform.LocalContext.current
            val unavailable = stringResource(R.string.player_lyrics_unavailable)
            var syncOpen by remember { mutableStateOf(false) }
            Row(
                Modifier.align(Alignment.TopEnd)
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f), androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .padding(start = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (translation) {
                    TranslationState.Loading -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    // Weighted, so the five buttons are measured first and the note takes what is left.
                    TranslationState.SameLanguage -> Text(stringResource(R.string.player_translate_same), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    TranslationState.Failed -> Text(stringResource(R.string.player_translate_failed), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    else -> Unit
                }
                // Nudges this song's lines earlier/later; saved per song on this phone.
                if (onOffsetChange != null) {
                    IconButton(
                        onClick = {
                            if (lyrics == null) android.widget.Toast.makeText(context, unavailable, android.widget.Toast.LENGTH_SHORT).show()
                            else syncOpen = true
                        },
                        modifier = Modifier.testTag("lyrics_sync_button"),
                    ) {
                        Icon(
                            Icons.Rounded.Sync,
                            stringResource(R.string.player_lyrics_sync),
                            tint = if (offsetMs != 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                // The personal collection of saved lines (kept even for songs without lyrics).
                if (onShowSavedLines != null) {
                    IconButton(onClick = onShowSavedLines, modifier = Modifier.testTag("saved_lines_button")) {
                        Icon(Icons.Rounded.BookmarkBorder, stringResource(R.string.player_saved_lines_title))
                    }
                }
                if (onTranslate != null) {
                    androidx.compose.material3.IconButton(
                        onClick = {
                            if (lyrics == null) android.widget.Toast.makeText(context, unavailable, android.widget.Toast.LENGTH_SHORT).show()
                            else onTranslate()
                        },
                    ) {
                        androidx.compose.material3.Icon(
                            Icons.Rounded.Translate,
                            stringResource(R.string.player_translate),
                            tint = if (translation != TranslationState.Off) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (onDownload != null) {
                    androidx.compose.material3.IconButton(
                        onClick = {
                            if (lyrics == null) android.widget.Toast.makeText(context, unavailable, android.widget.Toast.LENGTH_SHORT).show()
                            else onDownload(lyrics)
                        },
                    ) {
                        androidx.compose.material3.Icon(Icons.Rounded.Download, stringResource(com.spotineil.core.ui.R.string.lyrics_download))
                    }
                }
                // Karaoke opens for every song; without timed lines its own screen says so.
                if (onKaraoke != null) {
                    androidx.compose.material3.IconButton(onClick = onKaraoke) {
                        androidx.compose.material3.Icon(Icons.Rounded.Fullscreen, stringResource(R.string.player_karaoke))
                    }
                }
            }
            if (syncOpen) {
                LyricsSyncDialog(
                    offsetMs = offsetMs,
                    onApply = { onOffsetChange?.invoke(it) },
                    onDismiss = { syncOpen = false },
                )
            }
        }
    }
}

/**
 * Nudges this song's lines earlier or later (draft first, applied on Done): steppers for big
 * jumps, a slider for the fine tuning in between, and Reset back to the delivered timings.
 */
@Composable
private fun LyricsSyncDialog(offsetMs: Long, onApply: (Long) -> Unit, onDismiss: () -> Unit) {
    var draft by remember(offsetMs) { mutableFloatStateOf(offsetMs.toFloat()) }
    fun shifted(deltaMs: Long) {
        draft = (draft + deltaMs).coerceIn(-30_000f, 30_000f)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_lyrics_sync)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.player_lyrics_sync_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    formatOffset(draft.roundToLong()),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().testTag("lyrics_sync_offset"),
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { shifted(-1_000) }) { Text("−1s") }
                    TextButton(onClick = { shifted(-100) }) { Text("−100ms") }
                    TextButton(onClick = { shifted(100) }) { Text("+100ms") }
                    TextButton(onClick = { shifted(1_000) }) { Text("+1s") }
                }
                Slider(
                    value = draft,
                    onValueChange = { draft = it },
                    valueRange = -5_000f..5_000f,
                    steps = 99,
                    modifier = Modifier.testTag("lyrics_sync_slider"),
                )
                TextButton(onClick = { draft = 0f }) {
                    Text(stringResource(R.string.player_lyrics_sync_reset))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(draft.roundToLong()) }) {
                Text(stringResource(R.string.player_lyrics_sync_done))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

private fun formatOffset(offsetMs: Long): String =
    if (offsetMs == 0L) "0 s" else String.format(java.util.Locale.US, "%+.1f s", offsetMs / 1000f)

@Composable
private fun LyricsList(
    lyrics: Lyrics,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onShareLine: ((String) -> Unit)?,
    translated: List<String>?,
    offsetMs: Long = 0,
    onSaveLine: ((LyricLine) -> Unit)? = null,
    appearance: com.spotineil.core.model.LyricsAppearance = com.spotineil.core.model.LyricsAppearance(),
) {
    val listState = rememberLazyListState()
    val effectiveMs = positionMs - offsetMs
    val current = lyrics.indexAt(effectiveMs)
    var menuLine by remember { mutableStateOf<LyricLine?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current

    // Appearance resolution (Settings → Appearance → Lyrics appearance). Defaults reproduce
    // the long-standing panel: app font, solid highlight, dimmed past/future lines.
    val onAccentBg = appearance.background == com.spotineil.core.model.LyricsBackground.Accent
    val activeBase = if (onAccentBg) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        appearance.activeColor.argb?.let { androidx.compose.ui.graphics.Color(it) }
            ?: MaterialTheme.colorScheme.onSurface
    }
    val inactiveBase = if (onAccentBg) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        appearance.inactiveColor.argb?.let { androidx.compose.ui.graphics.Color(it) }
            ?: MaterialTheme.colorScheme.onSurface
    }
    val centered = appearance.layout == com.spotineil.core.model.LyricsLayout.Centered ||
        appearance.layout == com.spotineil.core.model.LyricsLayout.Karaoke
    val layoutScale = if (appearance.layout == com.spotineil.core.model.LyricsLayout.Karaoke) 1.4f else 1f
    fun lineFraction(i: Int): Float {
        val line = lyrics.lines.getOrNull(i) ?: return 0f
        val end = lyrics.lines.getOrNull(i + 1)?.timeMs ?: (line.timeMs + 4000L)
        if (end <= line.timeMs) return 1f
        return ((effectiveMs - line.timeMs).toFloat() / (end - line.timeMs)).coerceIn(0f, 1f)
    }
    fun lineWeight(active: Boolean): FontWeight = when (appearance.weight) {
        com.spotineil.core.model.LyricsWeight.Follow -> if (active) FontWeight.ExtraBold else FontWeight.Bold
        com.spotineil.core.model.LyricsWeight.Normal -> FontWeight.Normal
        com.spotineil.core.model.LyricsWeight.Bold -> FontWeight.Bold
        com.spotineil.core.model.LyricsWeight.ExtraBold -> FontWeight.ExtraBold
    }
    val baseStyle = MaterialTheme.typography.headlineSmall
    fun lineStyle(active: Boolean): androidx.compose.ui.text.TextStyle = baseStyle.copy(
        fontFamily = appearance.font?.let { com.spotineil.core.designsystem.theme.appFontFamily(it) }
            ?: baseStyle.fontFamily,
        fontSize = (baseStyle.fontSize.value * appearance.fontScale * layoutScale).coerceIn(12f, 72f).sp,
        fontWeight = lineWeight(active),
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        shadow = if (active && appearance.highlight == com.spotineil.core.model.LyricsHighlight.Glow) {
            androidx.compose.ui.graphics.Shadow(
                color = activeBase,
                offset = androidx.compose.ui.geometry.Offset.Zero,
                blurRadius = 16f,
            )
        } else null,
    )

    @Composable
    fun LineText(i: Int, line: LyricLine) {
        val active = lyrics.isSynced && i == current
        val past = lyrics.isSynced && i < current
        val frac = if (active) lineFraction(i) else 0f
        // How the line arrives when it becomes the sung one (release: it stays put afterwards).
        val enter = remember(line.timeMs, appearance.animation) {
            androidx.compose.animation.core.Animatable(1f)
        }
        LaunchedEffect(active, appearance.animation) {
            if (active && appearance.animation != com.spotineil.core.model.LyricsAnimation.None) {
                enter.snapTo(0f)
                enter.animateTo(1f, androidx.compose.animation.core.tween(420))
            }
        }
        val targetColor = when {
            !lyrics.isSynced -> inactiveBase
            active -> when (appearance.highlight) {
                com.spotineil.core.model.LyricsHighlight.Gradient ->
                    androidx.compose.ui.graphics.lerp(inactiveBase, activeBase, frac)
                com.spotineil.core.model.LyricsHighlight.WordReveal -> inactiveBase
                else -> activeBase
            }
            past -> inactiveBase.copy(alpha = 0.55f)
            else -> inactiveBase.copy(alpha = 0.35f)
        }
        val color by animateColorAsState(targetColor, label = "lyricColor")
        val wordSplit = active && (
            appearance.highlight == com.spotineil.core.model.LyricsHighlight.WordReveal ||
                appearance.animation == com.spotineil.core.model.LyricsAnimation.WordReveal
            )
        val styledText: androidx.compose.ui.text.AnnotatedString? = if (wordSplit) {
            val plain = line.text.ifBlank { "♪" }
            val words = plain.split(" ")
            val revealedByPosition = (frac * words.size).toInt() + if (frac > 0f) 1 else 0
            val revealedByAnimation = if (appearance.animation == com.spotineil.core.model.LyricsAnimation.WordReveal) {
                (enter.value * words.size).toInt()
            } else {
                words.size
            }
            val shown = minOf(revealedByPosition, revealedByAnimation).coerceIn(0, words.size)
            androidx.compose.ui.text.buildAnnotatedString {
                words.forEachIndexed { wi, word ->
                    val wordColor = if (wi < shown) activeBase else inactiveBase.copy(alpha = 0.45f)
                    withStyle(androidx.compose.ui.text.SpanStyle(color = wordColor)) { append(word) }
                    if (wi < words.lastIndex) append(" ")
                }
            }
        } else null
        Column(
            Modifier.graphicsLayer {
                if (active) {
                    when (appearance.animation) {
                        com.spotineil.core.model.LyricsAnimation.Fade,
                        com.spotineil.core.model.LyricsAnimation.WordReveal -> alpha = enter.value
                        com.spotineil.core.model.LyricsAnimation.SlideUp -> {
                            translationY = (1f - enter.value) * 36f
                            alpha = enter.value
                        }
                        com.spotineil.core.model.LyricsAnimation.Scale -> {
                            val s = 0.92f + 0.08f * enter.value
                            scaleX = s
                            scaleY = s
                            alpha = enter.value
                        }
                        com.spotineil.core.model.LyricsAnimation.None -> Unit
                    }
                }
            },
        ) {
            Text(
                text = styledText ?: androidx.compose.ui.text.AnnotatedString(line.text.ifBlank { "♪" }),
                style = lineStyle(active),
                color = color,
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { if (lyrics.isSynced) onSeek(line.timeMs + offsetMs) },
                        onLongClick = {
                            if (line.text.isNotBlank()) {
                                if (onSaveLine != null) menuLine = line
                                else onShareLine?.invoke(line.text)
                            }
                        },
                    )
                    .padding(vertical = 8.dp)
                    .testTag("lyric_line_$i"),
            )
            if (active && appearance.highlight == com.spotineil.core.model.LyricsHighlight.Underline) {
                Box(
                    Modifier
                        .fillMaxWidth(frac.coerceAtLeast(0.02f))
                        .height(3.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .background(activeBase),
                )
            }
            translated?.getOrNull(i)?.takeIf { it.isNotBlank() && line.text.isNotBlank() }?.let { t ->
                Text(
                    t,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = (MaterialTheme.typography.titleMedium.fontSize.value * appearance.fontScale).coerceIn(10f, 48f).sp,
                    ),
                    color = color.copy(alpha = color.alpha * 0.75f),
                    textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                )
            }
        }
    }

    @Composable
    fun LineMenuDialog() {
        menuLine?.let { picked ->
            AlertDialog(
                onDismissRequest = { menuLine = null },
                title = { Text(picked.text.trim(), maxLines = 2) },
                confirmButton = {
                    TextButton(onClick = {
                        menuLine = null
                        onSaveLine?.invoke(picked)
                        android.widget.Toast.makeText(
                            context,
                            R.string.player_lyrics_line_saved,
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }) {
                        Text(stringResource(R.string.player_lyrics_save_line))
                    }
                },
                dismissButton = {
                    Row {
                        if (onShareLine != null) {
                            TextButton(onClick = {
                                menuLine = null
                                onShareLine.invoke(picked.text)
                            }) {
                                Text(stringResource(R.string.player_lyrics_share_line))
                            }
                        }
                        TextButton(onClick = { menuLine = null }) {
                            Text(stringResource(android.R.string.cancel))
                        }
                    }
                },
            )
        }
    }

    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var lastUserScroll by remember { mutableLongStateOf(0L) }
    if (isDragged) lastUserScroll = System.currentTimeMillis()

    val windowed = (
        appearance.layout == com.spotineil.core.model.LyricsLayout.Focused ||
            appearance.layout == com.spotineil.core.model.LyricsLayout.Karaoke
        ) && lyrics.isSynced
    val visiblePairs: List<Pair<Int, LyricLine>> = if (windowed) {
        if (current < 0) {
            lyrics.lines.firstOrNull()?.let { listOf(0 to it) }.orEmpty()
        } else {
            val from = (current - 1).coerceAtLeast(0)
            val to = (current + 1).coerceAtMost(lyrics.lines.lastIndex)
            (from..to).map { it to lyrics.lines[it] }
        }
    } else {
        lyrics.lines.withIndex().map { it.index to it.value }
    }

    // Current-line-only layout: one big centered line instead of the scrolling list.
    if (appearance.layout == com.spotineil.core.model.LyricsLayout.CurrentOnly && lyrics.isSynced) {
        Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            val idx = current.coerceAtLeast(0)
            lyrics.lines.getOrNull(idx)?.let { LineText(idx, it) }
        }
        LineMenuDialog()
        return
    }

    LaunchedEffect(current) {
        if (!lyrics.isSynced || current < 0) return@LaunchedEffect
        if (System.currentTimeMillis() - lastUserScroll < 3_000) return@LaunchedEffect
        if (windowed) {
            val pos = visiblePairs.indexOfFirst { it.first == current }
            if (pos >= 0) listState.scrollToItem(pos)
            return@LaunchedEffect
        }
        val viewport = listState.layoutInfo.viewportSize.height
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == current }
        if (info != null) {
            // Smoothly bring the active line to ~1/3 of the viewport.
            listState.animateScrollBy((info.offset - viewport / 3).toFloat())
        } else {
            listState.animateScrollToItem(current, -viewport / 3)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 120.dp),
    ) {
        itemsIndexed(visiblePairs, key = { _, pair -> "${pair.first}:${pair.second.timeMs}" }) { _, pair ->
            LineText(pair.first, pair.second)
        }
        if (!windowed) {
            item {
                Text(
                    stringResource(R.string.player_lyrics_source),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
        }
    }

    // Long-pressing a line offers sharing it as a picture or saving it to the collection.
    LineMenuDialog()
}
