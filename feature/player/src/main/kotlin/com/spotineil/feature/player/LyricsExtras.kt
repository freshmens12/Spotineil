package com.spotineil.feature.player

import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.spotineil.core.designsystem.component.rememberDominantColor
import com.spotineil.core.designsystem.theme.scaledSp
import com.spotineil.core.player.VoiceRemoval
import com.spotineil.core.player.step
import com.spotineil.core.model.Lyrics
import java.io.File

/**
 * Full-screen karaoke: the current line large in the middle, the next one below it, the line
 * before above it, over the song's colours. Back or ✕ closes it.
 */
@Composable
fun KaraokeScreen(
    lyrics: Lyrics?,
    positionMs: Long,
    durationMs: Long,
    title: String,
    artist: String,
    imageUrl: String?,
    isPlaying: Boolean,
    isLoading: Boolean = false,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit,
    voiceRemoval: VoiceRemoval = VoiceRemoval.Off,
    voiceModelDownloaded: () -> Boolean = { true },
    onKaraokeOpen: (Boolean) -> Unit = {},
    lyricsLoading: Boolean = false,
    onVocalsRemovedChange: (Boolean) -> Unit = {},
    abRepeat: com.spotineil.core.player.AbRepeatState = com.spotineil.core.player.AbRepeatState(),
    onCycleAbRepeat: () -> Unit = {},
    onClearAbRepeat: () -> Unit = {},
) {
    BackHandler(onBack = onClose)
    // Open: the player reads ahead so the voice can be found in time. Closing (by hand, or when a
    // song without lyrics starts) brings the vocals back.
    val latestOpen by androidx.compose.runtime.rememberUpdatedState(onKaraokeOpen)
    androidx.compose.runtime.DisposableEffect(Unit) {
        latestOpen(true)
        onDispose { latestOpen(false) }
    }
    var askDownload by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val failedText = stringResource(R.string.karaoke_vocals_failed)
    androidx.compose.runtime.LaunchedEffect(voiceRemoval) {
        if (voiceRemoval == VoiceRemoval.Failed) {
            android.widget.Toast.makeText(context, failedText, android.widget.Toast.LENGTH_LONG).show()
            onVocalsRemovedChange(false)
        }
    }
    if (askDownload) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { askDownload = false },
            title = { Text(stringResource(R.string.karaoke_download_title)) },
            text = { Text(stringResource(R.string.karaoke_download_message)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    askDownload = false
                    onVocalsRemovedChange(true)
                }) { Text(stringResource(R.string.karaoke_download_ok)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { askDownload = false }) { Text(stringResource(R.string.karaoke_download_cancel)) }
            },
        )
    }
    val onVocalsClick = {
        when {
            voiceRemoval != VoiceRemoval.Off && voiceRemoval != VoiceRemoval.Failed -> onVocalsRemovedChange(false)
            voiceModelDownloaded() -> onVocalsRemovedChange(true)
            else -> askDownload = true
        }
    }
    val dominant by rememberDominantColor(imageUrl, Color(0xFF3A2A6A))
    // over artwork, always light
    val top = lerp(dominant.copy(alpha = 1f), Color.Black, 0.25f)
    val bottom = lerp(dominant.copy(alpha = 1f), Color.Black, 0.8f)
    val lines = lyrics?.lines.orEmpty().filter { it.text.isNotBlank() }
    val current = if (lyrics?.isSynced == true) lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0) else 0
    val noLyricsText = stringResource(R.string.player_lyrics_unavailable)

    Box(Modifier.fillMaxSize().blockTouches().background(Brush.verticalGradient(listOf(top, bottom)))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(artist, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    abRepeat.aMs?.let { a ->
                        Text(
                            stringResource(R.string.player_ab_range, formatAbTime(a), abRepeat.bMs?.let { formatAbTime(it) } ?: "--:--"),
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                        )
                    }
                }
                AbRepeatButton(abRepeat, onCycle = onCycleAbRepeat, onClear = onClearAbRepeat)
                VocalsButton(voiceRemoval, onClick = onVocalsClick)
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, stringResource(R.string.player_collapse), tint = Color.White) }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (lines.isEmpty()) {
                    if (lyricsLoading) {
                        androidx.compose.material3.CircularProgressIndicator(color = Color.White.copy(alpha = 0.6f), strokeWidth = 2.dp)
                    } else {
                        Text(noLyricsText, color = Color.White.copy(alpha = 0.6f), fontSize = scaledSp(22.sp), textAlign = TextAlign.Center)
                    }
                }
                lines.getOrNull(current - 1)?.let {
                    Text(it.text, color = Color.White.copy(alpha = 0.35f), fontSize = scaledSp(22.sp), textAlign = TextAlign.Center, lineHeight = scaledSp(28.sp))
                    Spacer(Modifier.height(24.dp))
                }
                AnimatedContent(
                    targetState = lines.getOrNull(current)?.text.orEmpty(),
                    transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
                    label = "karaokeLine",
                ) { text ->
                    Text(text, color = Color.White, fontSize = scaledSp(36.sp), fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, lineHeight = scaledSp(44.sp))
                }
                lines.getOrNull(current + 1)?.let {
                    Spacer(Modifier.height(24.dp))
                    Text(it.text, color = Color.White.copy(alpha = 0.55f), fontSize = scaledSp(24.sp), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = scaledSp(30.sp))
                }
            }
            if (durationMs > 0) {
                LinearProgressIndicator(
                    progress = { (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                )
            }
            Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
                IconButton(onClick = onTogglePlay) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(32.dp),
                        )
                    } else {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

/** A–B repeat button in the karaoke header: tap sets A, then B, then clears; long-press clears. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AbRepeatButton(state: com.spotineil.core.player.AbRepeatState, onCycle: () -> Unit, onClear: () -> Unit) {
    val looping = state.isLooping
    val label = stringResource(
        when (state.step()) {
            com.spotineil.core.player.AbStep.SetA -> R.string.player_ab_set_a
            com.spotineil.core.player.AbStep.SetB -> R.string.player_ab_set_b
            com.spotineil.core.player.AbStep.On -> R.string.player_ab_on
        },
    )
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (looping) Color.White else Color.Transparent)
            .combinedClickable(onClick = onCycle, onLongClick = onClear),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.RepeatOne,
            label,
            tint = if (looping) Color.Black else Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** m:ss for the A–B range line. */
private fun formatAbTime(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(total / 60, total % 60)
}

/**
 * Mic icon next to Close. Crossed out on a white circle while the singer's voice is taken out; a
 * ring shows the model download, or spins while the next part of the song is being prepared.
 */
@Composable
private fun VocalsButton(state: VoiceRemoval, onClick: () -> Unit) {
    val removed = state == VoiceRemoval.Removing
    val busy = state is VoiceRemoval.Downloading || state == VoiceRemoval.Preparing
    Box(contentAlignment = Alignment.Center) {
        when (state) {
            is VoiceRemoval.Downloading -> androidx.compose.material3.CircularProgressIndicator(
                progress = { state.progress },
                modifier = Modifier.size(44.dp),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.2f),
                strokeWidth = 2.5.dp,
            )
            VoiceRemoval.Preparing -> androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(44.dp),
                color = Color.White,
                strokeWidth = 2.5.dp,
            )
            else -> Unit
        }
        IconButton(
            onClick = onClick,
            colors = androidx.compose.material3.IconButtonDefaults.iconButtonColors(
                containerColor = if (removed) Color.White else Color.Transparent,
                contentColor = if (removed) Color.Black else Color.White,
            ),
        ) {
            Icon(
                if (removed || busy) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                contentDescription = stringResource(
                    when {
                        state is VoiceRemoval.Downloading -> R.string.karaoke_vocals_downloading
                        state == VoiceRemoval.Preparing -> R.string.karaoke_vocals_preparing
                        removed -> R.string.karaoke_vocals_off
                        else -> R.string.karaoke_vocals_on
                    },
                ),
            )
        }
    }
}

/** Draws a lyric line on a card (with the song and artist) and opens the share sheet with it. */
fun shareLyricLine(context: Context, line: String, title: String, artist: String) {
    val w = 1080
    val h = 1080
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
        shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF1DB954.toInt(), 0xFF191414.toInt(), Shader.TileMode.CLAMP)
    })
    val pad = 90f
    val big = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 76f; typeface = Typeface.DEFAULT_BOLD }
    val layout = StaticLayout.Builder.obtain("“$line”", 0, line.length + 2, big, (w - 2 * pad).toInt())
        .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(10f, 1f).setMaxLines(7).build()
    c.save()
    c.translate(pad, (h - layout.height) / 2f - 60f)
    layout.draw(c)
    c.restore()
    val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 42f; typeface = Typeface.DEFAULT_BOLD }
    c.drawText(title.take(34), pad, h - 190f, small)
    small.typeface = Typeface.DEFAULT
    small.alpha = 210
    c.drawText(artist.take(40), pad, h - 135f, small)
    small.textSize = 30f
    small.alpha = 170
    c.drawText("Spotineil", pad, h - 70f, small)

    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(dir, "spotineil-lyric.png")
    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "“$line” — $title, $artist")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.player_share_lyric)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/**
 * Car mode and party mode: just the song and very large controls, easy to hit while driving or
 * with the phone in the middle of a room. Party mode can lock skipping behind a passcode.
 */
@Composable
fun CarModeScreen(
    title: String,
    artist: String,
    imageUrl: String?,
    isPlaying: Boolean,
    isLoading: Boolean = false,
    isLiked: Boolean?,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onLike: () -> Unit,
    onClose: () -> Unit,
    /** "Party mode" while it is party mode; null for car mode. */
    heading: String? = null,
    /** Skipping and pausing need the passcode first. */
    locked: Boolean = false,
    /** Tapping the lock (or a control while locked) asks for the passcode. Null hides the lock. */
    onLockClick: (() -> Unit)? = null,
    /** Voice search ("play <song>"): the microphone button. Null hides it. While locked it asks for the passcode instead. */
    onVoiceClick: (() -> Unit)? = null,
) {
    BackHandler(onBack = onClose)
    val dominant by rememberDominantColor(imageUrl, Color(0xFF202020))
    // over artwork, always light
    Box(Modifier.fillMaxSize().blockTouches().background(Brush.verticalGradient(listOf(lerp(dominant.copy(alpha = 1f), Color.Black, 0.5f), Color.Black)))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(heading ?: stringResource(R.string.player_car_mode), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (onVoiceClick != null) {
                    IconButton(onClick = { if (locked) onLockClick?.invoke() else onVoiceClick() }, modifier = Modifier.padding(4.dp)) {
                        Icon(Icons.Rounded.Mic, stringResource(R.string.player_voice_search), tint = Color.White, modifier = Modifier.padding(4.dp))
                    }
                }
                if (onLockClick != null) {
                    IconButton(onClick = onLockClick, modifier = Modifier.padding(4.dp)) {
                        Icon(
                            if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            stringResource(if (locked) R.string.player_party_unlock else R.string.player_party_lock),
                            tint = Color.White,
                        )
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.padding(4.dp)) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.player_collapse), tint = Color.White, modifier = Modifier.padding(4.dp))
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                Text(title, color = Color.White, fontSize = scaledSp(40.sp), fontWeight = FontWeight.ExtraBold, lineHeight = scaledSp(46.sp), maxLines = 2)
                Text(artist, color = Color.White.copy(alpha = 0.75f), fontSize = scaledSp(26.sp), maxLines = 1, modifier = Modifier.padding(top = 8.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                // Locked: every control asks for the passcode first, pause included.
                CarButton(
                    Icons.Rounded.SkipPrevious,
                    stringResource(R.string.player_previous),
                    if (locked) ({ onLockClick?.invoke(); Unit }) else onPrevious,
                    locked = locked,
                )
                CarButton(
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                    if (locked) ({ onLockClick?.invoke(); Unit }) else onTogglePlay,
                    big = true,
                    loading = isLoading,
                    locked = locked,
                )
                CarButton(
                    Icons.Rounded.SkipNext,
                    stringResource(R.string.player_next),
                    if (locked) ({ onLockClick?.invoke(); Unit }) else onNext,
                    locked = locked,
                )
            }
            if (isLiked != null) {
                Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                    CarButton(if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(if (isLiked) R.string.player_unlike else R.string.player_like), onLike)
                }
            }
        }
    }
}

/**
 * Keeps touches on a full-screen page: a background only hides what is behind it, and touches would
 * still reach the (invisible) player's buttons and lyrics. Listening for touches is enough to be
 * the one that gets them. They aren't consumed: that would cancel presses on the page's own buttons.
 */
internal fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent()
    }
}

@Composable
private fun CarButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    big: Boolean = false,
    loading: Boolean = false,
    /** A passcode comes first: a small lock sits on the corner, so the button still looks usable. */
    locked: Boolean = false,
) {
    val size = if (big) 120.dp else 96.dp
    Box(Modifier.size(size)) {
        androidx.compose.material3.FilledIconButton(
            onClick = onClick,
            modifier = Modifier.fillMaxSize(),
            colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
                containerColor = if (big) Color.White else Color.White.copy(alpha = 0.14f),
                contentColor = if (big) Color.Black else Color.White,
            ),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    color = if (big) Color.Black else Color.White,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(if (big) 56.dp else 40.dp),
                )
            } else {
                Icon(icon, label, Modifier.size(if (big) 64.dp else 48.dp))
            }
        }
        if (locked) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(30.dp)
                    .background(Color.Black.copy(alpha = 0.8f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.size(17.dp))
            }
        }
    }
}
