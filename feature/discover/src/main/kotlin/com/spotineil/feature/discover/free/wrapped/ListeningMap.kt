package com.spotineil.feature.discover.free.wrapped

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.repository.PlayLogRepository
import com.spotineil.core.data.repository.YearListening
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.feature.discover.R
import com.spotineil.feature.discover.free.FreeNavigation
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The listening map: minutes per day, and the same numbers year by year. */
data class ListeningMapUi(
    val loading: Boolean = true,
    val days: Map<LocalDate, Long> = emptyMap(),
    val years: List<YearListening> = emptyList(),
    val year: Int = LocalDate.now().year,
)

@HiltViewModel
class ListeningMapViewModel @Inject constructor(private val playLog: PlayLogRepository) : ViewModel() {
    private val _state = MutableStateFlow(ListeningMapUi())
    val state: StateFlow<ListeningMapUi> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val days = runCatching { playLog.dailyMinutes() }.getOrDefault(emptyList())
            val years = runCatching { playLog.years() }.getOrDefault(emptyList())
            val thisYear = LocalDate.now().year
            val shown = if (days.any { it.date.year == thisYear }) thisYear else days.lastOrNull()?.date?.year ?: thisYear
            _state.value = ListeningMapUi(
                loading = false,
                days = days.associate { it.date to it.minutes },
                years = years,
                year = shown,
            )
        }
    }

    fun selectYear(year: Int) {
        _state.value = _state.value.copy(year = year)
    }
}

@Composable
fun ListeningMapScreen(nav: FreeNavigation, viewModel: ListeningMapViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val years = (state.years.map { it.year } + LocalDate.now().year).distinct().sortedDescending()
    val shown = state.years.firstOrNull { it.year == state.year }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = nav.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.free_back)) }
            Text(
                stringResource(R.string.map_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = nav.onListeningTimeline) {
                Icon(Icons.Rounded.Timeline, stringResource(R.string.timeline_title))
            }
        }
        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 24.dp)) {
                item(key = "goals") {
                    val goalsViewModel: TimelineGoalsViewModel = hiltViewModel()
                    val goals by goalsViewModel.goals.collectAsStateWithLifecycle()
                    androidx.compose.runtime.LaunchedEffect(Unit) { goalsViewModel.refreshGoals() }
                    GoalsCard(goals, modifier = Modifier.padding(top = 8.dp))
                }
                item(key = "years") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(years, key = { it }) { year ->
                            FilterChip(
                                selected = year == state.year,
                                onClick = { viewModel.selectYear(year) },
                                label = { Text(year.toString()) },
                            )
                        }
                    }
                }
                item(key = "summary") {
                    YearSummary(year = state.year, stat = shown, dayCount = state.days.keys.count { it.year == state.year })
                }
                item(key = "heatmap") {
                    HeatmapCard(
                        days = state.days.filterKeys { it.year == state.year },
                        year = state.year,
                    )
                }
                item(key = "legend") { HeatLegend(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                item(key = "header") {
                    Text(
                        stringResource(R.string.map_years),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
                    )
                }
                if (state.years.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            stringResource(R.string.map_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                items(state.years, key = { it.year }) { stat ->
                    val older = state.years.firstOrNull { it.year == stat.year - 1 }
                    YearRow(stat = stat, older = older)
                }
            }
        }
    }
}

@Composable
private fun YearSummary(year: Int, stat: YearListening?, dayCount: Int) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (stat == null) {
            Text(
                stringResource(R.string.map_no_year, year),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
        Text(
            stringResource(R.string.map_minutes, "%,d".format(stat.minutes)),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
        )
        Text(
            listOf(
                stringResource(R.string.map_days, dayCount),
                stringResource(R.string.map_songs, stat.songs),
            ).joinToString(" • "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        stat.topArtist?.let {
            Text(
                stringResource(R.string.map_top_artist, it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        }
    }
}

/**
 * One square per day of [year], Monday at the top: darker and greener the more that day was
 * listened to. Scrolls sideways like a calendar.
 */
@Composable
private fun HeatmapCard(days: Map<LocalDate, Long>, year: Int) {
    val start = LocalDate.of(year, 1, 1)
    val totalDays = ChronoUnit.DAYS.between(start, LocalDate.of(year, 12, 31)).toInt() + 1
    val firstColumn = start.dayOfWeek.value - 1
    val weeks = (firstColumn + totalDays + 6) / 7
    // Shade against this year's busiest day. Using every year's would leave a quieter year looking
    // almost empty next to one big day from another year.
    val max = days.filterKeys { it.year == year }.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val accent = MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            items(weeks) { week ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(7) { row ->
                        val index = week * 7 + row - firstColumn
                        val date = runCatching { start.plusDays(index.toLong()) }.getOrNull()
                        if (date != null && index in 0 until totalDays) {
                            val minutes = days[date] ?: 0L
                            Box(
                                Modifier
                                    .size(13.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(heatColor(minutes, max, base, accent)),
                            )
                        } else {
                            Spacer(Modifier.size(13.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatLegend(modifier: Modifier = Modifier) {
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val accent = MaterialTheme.colorScheme.primary
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.map_legend_less), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        listOf(0L, 5L, 15L, 30L, 60L).forEach { minutes ->
            Box(
                Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(heatColor(minutes, 60L, base, accent)),
            )
            Spacer(Modifier.width(3.dp))
        }
        Spacer(Modifier.width(5.dp))
        Text(stringResource(R.string.map_legend_more), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun heatColor(minutes: Long, max: Long, base: Color, accent: Color): Color = when {
    minutes <= 0L -> base
    minutes <= max / 4 -> accent.copy(alpha = 0.3f)
    minutes <= max / 2 -> accent.copy(alpha = 0.5f)
    minutes <= (max * 3) / 4 -> accent.copy(alpha = 0.72f)
    else -> accent
}

/** A year with its minutes, and how it compares with the year before. */
@Composable
private fun YearRow(stat: YearListening, older: YearListening?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stat.year.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(64.dp),
            )
            Text(
                stringResource(R.string.map_year_summary, stat.minutes, stat.songs),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                deltaLabel(stat.minutes, older),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        stat.topArtist?.let {
            Text(
                stringResource(R.string.map_year_top, it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 64.dp, top = 2.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun deltaLabel(minutes: Long, older: YearListening?): String {
    if (older == null || older.minutes <= 0L) return stringResource(R.string.map_new_year)
    val change = ((minutes - older.minutes) * 100.0 / older.minutes).toInt()
    return when {
        change > 2 -> stringResource(R.string.map_delta_up, change, older.year)
        change < -2 -> stringResource(R.string.map_delta_down, -change, older.year)
        else -> stringResource(R.string.map_delta_same, older.year)
    }
}
