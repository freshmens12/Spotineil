package com.spotineil.feature.discover.free.party

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.model.PartyRecap
import com.spotineil.core.model.recapTopAdders
import com.spotineil.feature.discover.R
import java.io.File

private val recapWhite = Color.White
private val recapWhite70 = Color.White.copy(alpha = 0.70f)
private val recapWhite45 = Color.White.copy(alpha = 0.45f)
private val recapAccent = Color(0xFFB794F6)

/** The end-of-party recap: what played, who added it, and a Share button for the card. */
@Composable
fun PartyRecapScreen(recap: PartyRecap, onDismiss: () -> Unit, onShare: () -> Unit) {
    BackHandler { onDismiss() }
    val topAdders = remember(recap.played) { recapTopAdders(recap.played) }
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF14062E), Color(0xFF1F0B3F), Color(0xFF0B0418))),
            ),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.free_back), tint = recapWhite)
                }
                Text(
                    stringResource(R.string.party_recap_title),
                    color = recapWhite,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Column {
                        Text(
                            recap.name.ifBlank { recap.code },
                            color = recapWhite,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(recapDate(recap.endedAt), color = recapWhite70, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.party_recap_songs, recap.played.size),
                            color = recapWhite70,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (recap.host.isNotBlank()) {
                            Text(
                                stringResource(R.string.party_recap_hosted_by, recap.host),
                                color = recapWhite70,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                if (topAdders.isNotEmpty()) {
                    item {
                        Column {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.party_recap_top_adders).uppercase(),
                                color = recapAccent,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                topAdders.forEach { (name, count) ->
                                    Text(
                                        "$name · $count",
                                        color = recapWhite,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier
                                            .background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(50))
                                            .border(1.dp, recapAccent.copy(alpha = 0.45f), RoundedCornerShape(50))
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.party_recap_played).uppercase(),
                        color = recapAccent,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (recap.played.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.party_recap_empty),
                            color = recapWhite70,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                }
                itemsIndexed(
                    recap.played,
                    key = { index, item -> "${item.media.mediaId}#$index" },
                ) { _, item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(14.dp))
                            .padding(9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(item.media.artworkUrl, null, Modifier.size(44.dp), shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.media.title,
                                color = recapWhite,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                item.media.artist,
                                color = recapWhite70,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                item.addedBy?.takeIf { it.isNotBlank() }?.let {
                                    stringResource(R.string.party_recap_added_by, it)
                                } ?: stringResource(R.string.party_recap_added_by_host),
                                color = recapWhite45,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = recapWhite),
                ) {
                    Text(stringResource(R.string.party_recap_done), fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = recapAccent, contentColor = Color.Black),
                ) {
                    Text(stringResource(R.string.party_recap_share), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun recapDate(endedAt: String): String = if (endedAt.length >= 10) endedAt.substring(0, 10) else endedAt

/** Draws the 1080×1920 recap card and opens Android's share sheet with it. */
fun sharePartyRecap(context: Context, recap: PartyRecap) {
    val w = 1080
    val h = 1920
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    // Deep base, then two soft blobs of light: the same look as the Wrapped card.
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = 0xFF14062E.toInt() })
    fun blob(cx: Float, cy: Float, r: Float, color: Int) {
        c.drawCircle(
            cx, cy, r,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(cx, cy, r, color, 0x00000000, Shader.TileMode.CLAMP)
            },
        )
    }
    blob(820f, 320f, 880f, 0xCC7C3AED.toInt())
    blob(180f, 1480f, 820f, 0xB3EC4899.toInt())
    c.drawRect(
        0f, h * 0.55f, w.toFloat(), h.toFloat(),
        Paint().apply {
            shader = LinearGradient(
                0f, h * 0.55f, 0f, h.toFloat(), 0x0014062E, 0xDD14062E.toInt(), Shader.TileMode.CLAMP,
            )
        },
    )

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    fun text(t: String, x: Float, y: Float, size: Float, bold: Boolean = false, alpha: Int = 255) {
        paint.textSize = size
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.alpha = alpha
        c.drawText(t.take(34), x, y, paint)
    }

    text("SPOTINEIL PARTY", 90f, 190f, 46f, bold = true, alpha = 215)
    text(recap.name.ifBlank { recap.code }, 90f, 280f, 56f, bold = true)
    text(recapDate(recap.endedAt), 90f, 350f, 38f, alpha = 175)
    text(context.getString(R.string.party_recap_songs, recap.played.size), 90f, 420f, 40f, bold = true, alpha = 200)

    text(context.getString(R.string.party_recap_top_adders).uppercase(), 90f, 540f, 40f, bold = true, alpha = 200)
    recapTopAdders(recap.played).take(5).forEachIndexed { i, (name, count) ->
        val y = 625f + i * 66f
        text("${i + 1}", 90f, y, 44f, bold = true, alpha = 140)
        text("$name · $count", 170f, y, 44f, bold = true)
    }

    text(context.getString(R.string.party_recap_played).uppercase(), 90f, 990f, 40f, bold = true, alpha = 200)
    recap.played.take(10).forEachIndexed { i, item ->
        val y = 1085f + i * 76f
        text("${i + 1}  ${item.media.title} — ${item.media.artist}", 90f, y, 40f, bold = true)
        val added = item.addedBy?.takeIf { it.isNotBlank() }?.let {
            context.getString(R.string.party_recap_added_by, it)
        } ?: context.getString(R.string.party_recap_added_by_host)
        text(added, 130f, y + 32f, 28f, alpha = 160)
    }

    text("github.com/freshmens12/Spotineil", 90f, 1870f, 34f, alpha = 165)

    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(dir, "spotineil-party-recap.png")
    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, context.getString(R.string.party_recap_share_text))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(
            Intent.createChooser(send, context.getString(R.string.party_recap_share))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
