package com.spotineil.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.model.CoverStyle
import com.spotineil.core.model.VisualizerStyle
import com.spotineil.core.player.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class CoverStyleViewModel @Inject constructor(
    private val settings: SettingsRepository,
    player: PlaybackController,
) : ViewModel() {
    val style: StateFlow<CoverStyle?> = settings.settings.map { it.coverStyle }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The cover of the song playing now, to preview the styles with. */
    val nowPlayingImage: StateFlow<String?> = player.state.map { it.track?.imageUrl }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun select(style: CoverStyle) = viewModelScope.launch { settings.setCoverStyle(style) }

    /** Whether the visualizer is on. */
    val visualizerOn: StateFlow<Boolean?> = settings.settings.map { it.visualizerEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** What the visualizer shows. */
    val visualizerStyle: StateFlow<VisualizerStyle?> = settings.settings.map { it.visualizerStyle }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** [style] picks what shows over the cover; null turns the visualizer off. Choosing one turns it on. */
    fun selectVisualizer(style: VisualizerStyle?) = viewModelScope.launch {
        settings.setVisualizerEnabled(style != null)
        if (style != null) settings.setVisualizerStyle(style)
    }
}

/** Which group the sheet opens on: the cover styles, the visualizer, or both. */
enum class CoverSheetSection { Style, Visualizer, All }

/**
 * Picks how the Now playing cover looks, each choice shown live on the cover of the song playing.
 * A switcher at the top shows the cover styles, the visualizer, or both.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoverStyleSheet(
    previewImageUrl: String?,
    onDismiss: () -> Unit,
    initialSection: CoverSheetSection = CoverSheetSection.All,
    viewModel: CoverStyleViewModel = hiltViewModel(),
) {
    val current by viewModel.style.collectAsStateWithLifecycle()
    val playingImage by viewModel.nowPlayingImage.collectAsStateWithLifecycle()
    val visualizerOn by viewModel.visualizerOn.collectAsStateWithLifecycle()
    val visualizerStyle by viewModel.visualizerStyle.collectAsStateWithLifecycle()
    val image = previewImageUrl ?: playingImage
    val coverStyle = current ?: CoverStyle.Living
    var section by rememberSaveable { mutableStateOf(initialSection) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .testTag("cover_style_sheet"),
        ) {
            SectionSwitcher(section) { section = it }
            Spacer(Modifier.height(16.dp))

            if (section != CoverSheetSection.Visualizer) {
                Heading(stringResource(R.string.ui_cover_style))
                Hint(stringResource(R.string.ui_cover_style_hint))
                CoverStyle.entries.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { style ->
                            StyleTile(style, selected = style == current, image, Modifier.weight(1f)) { viewModel.select(style) }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            if (section != CoverSheetSection.Style) {
                if (section == CoverSheetSection.All) Spacer(Modifier.height(8.dp))
                Heading(stringResource(R.string.ui_visualizer))
                Hint(stringResource(R.string.ui_visualizer_hint))
                // Off, then each look, each drawn over the cover style in use so it can be seen.
                val options: List<VisualizerStyle?> = listOf(null) + VisualizerStyle.entries
                options.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { option ->
                            VisualizerTile(
                                option = option,
                                selected = if (option == null) visualizerOn == false else visualizerOn == true && visualizerStyle == option,
                                imageUrl = image,
                                coverStyle = coverStyle,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.selectVisualizer(option) },
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Cover style | Cover visualizer | All, the way the sheet's two halves are switched. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionSwitcher(selected: CoverSheetSection, onSelect: (CoverSheetSection) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CoverSheetSection.entries.forEach { option ->
            FilterChip(
                selected = selected == option,
                onClick = { onSelect(option) },
                label = {
                    Text(
                        stringResource(
                            when (option) {
                                CoverSheetSection.Style -> R.string.ui_cover_style
                                CoverSheetSection.Visualizer -> R.string.ui_visualizer
                                CoverSheetSection.All -> R.string.ui_cover_all
                            },
                        ),
                    )
                },
                modifier = Modifier.testTag("cover_section_${option.name}"),
            )
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
    )
}

@Composable
private fun StyleTile(style: CoverStyle, selected: Boolean, imageUrl: String?, modifier: Modifier, onClick: () -> Unit) {
    ChoiceTile(
        label = stringResource(style.labelRes()),
        selected = selected,
        tag = "cover_style_${style.name}",
        modifier = modifier,
        onClick = onClick,
    ) {
        // No visualizer in these thumbnails: it would hide the style this tile is meant to show.
        LivingCover(
            imageUrl,
            null,
            isPlaying = true,
            Modifier.matchParentSize(),
            RoundedCornerShape(8.dp),
            style = style,
            visualizer = false,
        )
    }
}

/** One visualizer look, drawn over the cover style in use; [option] null is Off. */
@Composable
private fun VisualizerTile(
    option: VisualizerStyle?,
    selected: Boolean,
    imageUrl: String?,
    coverStyle: CoverStyle,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    ChoiceTile(
        label = stringResource(option?.labelRes() ?: R.string.ui_visualizer_off),
        selected = selected,
        tag = "visualizer_${option?.name ?: "Off"}",
        modifier = modifier,
        onClick = onClick,
    ) {
        LivingCover(
            imageUrl,
            null,
            isPlaying = true,
            Modifier.matchParentSize(),
            RoundedCornerShape(8.dp),
            style = coverStyle,
            visualizer = option != null,
            visualizerStyle = option ?: VisualizerStyle.All,
        )
    }
}

@Composable
private fun ChoiceTile(
    label: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier,
    onClick: () -> Unit,
    preview: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape,
            )
            .clickable(onClick = onClick)
            .padding(10.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).padding(8.dp)) { preview() }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@StringRes
fun CoverStyle.labelRes(): Int = when (this) {
    CoverStyle.Still -> R.string.ui_cover_still
    CoverStyle.Living -> R.string.ui_cover_living
    CoverStyle.Vinyl -> R.string.ui_cover_vinyl
    CoverStyle.Disc -> R.string.ui_cover_disc
    CoverStyle.Beat -> R.string.ui_cover_beat
    CoverStyle.Tilt -> R.string.ui_cover_tilt
    CoverStyle.Ripples -> R.string.ui_cover_ripples
    CoverStyle.Cassette -> R.string.ui_cover_cassette
    CoverStyle.Neon -> R.string.ui_cover_neon
    CoverStyle.Immersive -> R.string.ui_cover_immersive
}

@StringRes
fun VisualizerStyle.labelRes(): Int = when (this) {
    VisualizerStyle.Bars -> R.string.ui_visualizer_bars
    VisualizerStyle.Waves -> R.string.ui_visualizer_waves
    VisualizerStyle.Lights -> R.string.ui_visualizer_lights
    VisualizerStyle.Dots -> R.string.ui_visualizer_dots
    VisualizerStyle.All -> R.string.ui_visualizer_all
}

@StringRes
fun CoverStyle.descriptionRes(): Int = when (this) {
    CoverStyle.Still -> R.string.ui_cover_still_desc
    CoverStyle.Living -> R.string.ui_cover_living_desc
    CoverStyle.Vinyl -> R.string.ui_cover_vinyl_desc
    CoverStyle.Disc -> R.string.ui_cover_disc_desc
    CoverStyle.Beat -> R.string.ui_cover_beat_desc
    CoverStyle.Tilt -> R.string.ui_cover_tilt_desc
    CoverStyle.Ripples -> R.string.ui_cover_ripples_desc
    CoverStyle.Cassette -> R.string.ui_cover_cassette_desc
    CoverStyle.Neon -> R.string.ui_cover_neon_desc
    CoverStyle.Immersive -> R.string.ui_cover_immersive_desc
}
