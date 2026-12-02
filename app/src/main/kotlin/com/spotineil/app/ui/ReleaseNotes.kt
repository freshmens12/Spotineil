package com.spotineil.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spotineil.core.designsystem.theme.dialogContainer

/** A part of the release notes ("Added", "Fixed"…) and its points. */
internal data class NoteSection(val title: String, val points: List<NotePoint>)

/** One change: its name (bold in the notes, can be empty) and what it says. */
internal data class NotePoint(val title: String, val text: String)

/**
 * The release notes (the changelog's Markdown) as sections and points: "### Added" starts a
 * section, "- **Name**: text" is a point. Lines that carry on a point are added to it.
 */
internal fun parseNotes(markdown: String): List<NoteSection> {
    val sections = mutableListOf<Pair<String, MutableList<NotePoint>>>()
    fun points(): MutableList<NotePoint> = sections.lastOrNull()?.second ?: mutableListOf<NotePoint>().also { sections += "" to it }
    for (raw in markdown.lines()) {
        val line = raw.trim()
        when {
            line.isEmpty() -> Unit
            line.startsWith("#") -> sections += line.trimStart('#').trim() to mutableListOf()
            line.startsWith("- ") || line.startsWith("* ") -> {
                val body = line.substring(2).trim()
                val named = Regex("""^\*\*(.+?)\*\*\s*:?\s*(.*)$""").find(body)
                points() += if (named != null) NotePoint(named.groupValues[1].trim(), named.groupValues[2].trim()) else NotePoint("", body)
            }
            else -> {
                val list = points()
                val last = list.lastOrNull()
                if (last == null) list += NotePoint("", line) else list[list.lastIndex] = last.copy(text = (last.text + " " + line).trim())
            }
        }
    }
    return sections.map { (title, list) -> NoteSection(title, list.toList()) }.filter { it.points.isNotEmpty() }
}

/** "**bold**" parts in bold, and no Markdown marks left over. */
internal fun noteText(text: String): AnnotatedString = buildAnnotatedString {
    text.replace("`", "").split("**").forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(part) } else append(part)
    }
}

/**
 * A roomy window for release notes: an icon and title in the middle, the changes in readable
 * sections that scroll, and two wide buttons below, one above the other.
 */
@Composable
internal fun ReleaseNotesDialog(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    notes: String?,
    fallback: String,
    primary: String,
    onPrimary: () -> Unit,
    secondary: String,
    onSecondary: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sections = remember(notes) { notes?.let(::parseNotes).orEmpty() }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = dialogContainer(),
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .testTag("release_notes_dialog"),
        ) {
            Column {
                Column(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(56.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp)) }
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                ) {
                    if (sections.isEmpty()) {
                        Text(fallback, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    sections.forEachIndexed { i, section ->
                        if (section.title.isNotEmpty()) {
                            Text(
                                section.title.uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = if (i == 0) 0.dp else 22.dp, bottom = 6.dp),
                            )
                        }
                        section.points.forEach { point -> NotePointRow(point) }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = onPrimary, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("release_notes_primary")) {
                        Text(primary, style = MaterialTheme.typography.titleSmall)
                    }
                    OutlinedButton(onClick = onSecondary, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("release_notes_secondary")) {
                        Text(secondary, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun NotePointRow(point: NotePoint) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Box(
            Modifier
                .padding(top = 8.dp, end = 12.dp)
                .size(6.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        )
        Column {
            if (point.title.isNotEmpty()) {
                Text(noteText(point.title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            if (point.text.isNotEmpty()) {
                Text(
                    noteText(point.text),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = if (point.title.isNotEmpty()) 3.dp else 0.dp),
                )
            }
        }
    }
}
