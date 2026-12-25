package com.spotineil.feature.discover.free.wrapped

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.repository.PlayLogRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.data.repository.TimelineEntry
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.MessageState
import com.spotineil.core.designsystem.component.formatDuration
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.designsystem.theme.LocalReduceMotion
import com.spotineil.core.model.goalStreaks
import com.spotineil.core.player.PlaybackController
import com.spotineil.feature.discover.R
import com.spotineil.feature.discover.free.FreeNavigation
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Listening-goal progress for the goals card (all zero while goals are off). */
data class GoalsUiState(
    val enabled: Boolean = false,
    val todayMinutes: Long = 0,
    val dailyGoal: Int = 60,
    val weekMinutes: Long = 0,
    val weeklyGoal: Int = 300,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val daysMetThisWeek: Int = 0,
)

/** One day on the timeline: its listens plus the day's summary numbers. */
data class TimelineUiState(
    val date: LocalDate = LocalDate.now(),
    val loading: Boolean = true,
    val entries: List<TimelineEntry> = emptyList(),
    val totalMinutes: Long = 0,
    val distinctArtists: Int = 0,
    val topArtist: String? = null,
    val topSong: String? = null,
    val busiestHour: Int? = null,
)

/**
 * Goals and the daily timeline, both worked out from the on-device play log (listens of at
 * least 30 s — the same rule Wrapped uses). Nothing here leaves the phone.
 */
@HiltViewModel
class TimelineGoalsViewModel @Inject constructor(
    private val playLog: PlayLogRepository,
    private val settingsRepo: SettingsRepository,
    private val player: PlaybackController,
) : ViewModel() {

    private val _goals = MutableStateFlow(GoalsUiState())
    val goals: StateFlow<GoalsUiState> = _goals.asStateFlow()

    private val _timeline = MutableStateFlow(TimelineUiState())
    val timeline: StateFlow<TimelineUiState> = _timeline.asStateFlow()

    init {
        refreshGoals()
        selectDate(LocalDate.now())
    }

    /** Re-reads the goal progress (call when a screen showing it comes to the front). */
    fun refreshGoals() = viewModelScope.launch {
        val settings = runCatching { settingsRepo.settings.first() }.getOrNull() ?: return@launch
        if (!settings.goalsEnabled) {
            _goals.value = GoalsUiState(enabled = false)
            return@launch
        }
        val days = runCatching { playLog.dailyMinutes(settings.goalsBaselineEpochMs) }
            .getOrDefault(emptyList())
            .associate { it.date to it.minutes }
        val today = LocalDate.now()
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekMinutes = days.entries.filter { !it.key.isBefore(weekStart) }.sumOf { it.value }
        val streaks = goalStreaks(days, settings.dailyGoalMinutes, today)
        _goals.value = GoalsUiState(
            enabled = true,
            todayMinutes = days[today] ?: 0L,
            dailyGoal = settings.dailyGoalMinutes,
            weekMinutes = weekMinutes,
            weeklyGoal = settings.weeklyGoalMinutes,
            currentStreak = streaks.current,
            longestStreak = streaks.longest,
            daysMetThisWeek = streaks.metThisWeek,
        )
    }

    private var dayJob: kotlinx.coroutines.Job? = null

    fun selectDate(date: LocalDate) {
        _timeline.value = _timeline.value.copy(date = date, loading = true)
        // Quick prev/next taps: only the last day asked for may land, never an older one late.
        dayJob?.cancel()
        dayJob = viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val entries = runCatching { playLog.entriesBetween(start, end) }.getOrDefault(emptyList())
            _timeline.value = summarizeDay(date, entries, zone)
        }
    }

    fun previousDay() = selectDate(_timeline.value.date.minusDays(1))

    fun nextDay() {
        val date = _timeline.value.date
        if (date.isBefore(LocalDate.now())) selectDate(date.plusDays(1))
    }

    fun today() = selectDate(LocalDate.now())

    fun play(entry: TimelineEntry) = player.playMedia(listOf(entry.media), 0)

    private fun summarizeDay(date: LocalDate, entries: List<TimelineEntry>, zone: ZoneId): TimelineUiState {
        fun artistOf(entry: TimelineEntry): String =
            entry.media.artist.substringBefore(',').trim()
        val topArtist = entries.map(::artistOf).filter { it.isNotBlank() }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val topSong = entries.groupingBy { it.media.mediaId }.eachCount().maxByOrNull { it.value }
            ?.let { count -> entries.firstOrNull { it.media.mediaId == count.key }?.media?.title }
        val busiestHour = entries
            .groupBy { Instant.ofEpochMilli(it.playedAt).atZone(zone).hour }
            .mapValues { (_, hourEntries) -> hourEntries.sumOf { it.listenedMs } }
            .maxByOrNull { it.value }?.key
        return TimelineUiState(
            date = date,
            loading = false,
            entries = entries,
            totalMinutes = entries.sumOf { it.listenedMs } / 60_000,
            distinctArtists = entries.map(::artistOf).filter { it.isNotBlank() }.distinct().size,
            topArtist = topArtist,
            topSong = topSong,
            busiestHour = busiestHour,
        )
    }
}

/** Today/week goal progress. Renders nothing while goals are off. */
@Composable
fun GoalsCard(state: GoalsUiState, modifier: Modifier = Modifier) {
    if (!state.enabled) return
    val dailyProgress = if (state.dailyGoal > 0) {
        (state.todayMinutes.toFloat() / state.dailyGoal).coerceIn(0f, 1f)
    } else {
        0f
    }
    val weeklyProgress = if (state.weeklyGoal > 0) {
        (state.weekMinutes.toFloat() / state.weeklyGoal).coerceIn(0f, 1f)
    } else {
        0f
    }
    val reached = state.todayMinutes >= state.dailyGoal && state.dailyGoal > 0
    val reachedScale by animateFloatAsState(
        if (reached || LocalReduceMotion.current) 1f else 0.85f,
        spring(dampingRatio = 0.6f, stiffness = 300f),
        label = "goalReached",
    )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.goals_today_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (state.currentStreak > 0) {
                    Text(
                        stringResource(R.string.goals_streak, state.currentStreak),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { dailyProgress },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.goals_today_progress, state.todayMinutes, state.dailyGoal),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!reached) {
                Text(
                    stringResource(R.string.goals_remaining, (state.dailyGoal - state.todayMinutes).coerceAtLeast(0)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.graphicsLayer {
                        scaleX = reachedScale
                        scaleY = reachedScale
                    },
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.goals_reached),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { weeklyProgress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.goals_week_progress, state.weekMinutes, state.weeklyGoal, state.daysMetThisWeek),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.longestStreak > 0) {
                Text(
                    stringResource(R.string.goals_longest, state.longestStreak),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** One day at a time: everything listened to, in the order it played, with day arrows. */
@Composable
fun ListeningTimelineScreen(nav: FreeNavigation, viewModel: TimelineGoalsViewModel = hiltViewModel()) {
    val state by viewModel.timeline.collectAsStateWithLifecycle()
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshGoals() }
    val zone = ZoneId.systemDefault()
    val timeFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
    val dateFormat = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.getDefault())
    val isToday = state.date == LocalDate.now()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = nav.onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.free_back))
            }
            Text(
                stringResource(R.string.timeline_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = viewModel::previousDay) {
                Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.timeline_previous_day))
            }
            Text(
                state.date.format(dateFormat),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            IconButton(onClick = viewModel::nextDay, enabled = !isToday) {
                Icon(Icons.Rounded.ChevronRight, stringResource(R.string.timeline_next_day))
            }
            TextButton(onClick = viewModel::today, enabled = !isToday) {
                Text(stringResource(R.string.timeline_today))
            }
        }
        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item(key = "goals") { GoalsCard(goals) }
                item(key = "summary") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SummaryRow(stringResource(R.string.timeline_minutes), state.totalMinutes.toString())
                            SummaryRow(stringResource(R.string.timeline_songs), state.entries.size.toString())
                            SummaryRow(stringResource(R.string.timeline_artists), state.distinctArtists.toString())
                            state.topArtist?.let { SummaryRow(stringResource(R.string.timeline_top_artist), it) }
                            state.topSong?.let { SummaryRow(stringResource(R.string.timeline_top_song), it) }
                            state.busiestHour?.let { hour ->
                                SummaryRow(
                                    stringResource(R.string.timeline_busiest),
                                    LocalTime.of(hour, 0).format(DateTimeFormatter.ofPattern("h a", Locale.getDefault())),
                                )
                            }
                        }
                    }
                }
                if (state.entries.isEmpty()) {
                    item(key = "empty") {
                        MessageState(
                            Icons.Rounded.MusicNote,
                            stringResource(R.string.timeline_empty),
                            null,
                        )
                    }
                }
                // playedAt is not unique in the play log (its key is an auto id), so the row index joins it.
                itemsIndexed(state.entries, key = { i, it -> "$i:${it.playedAt}" }) { _, entry ->
                    val cutShort = entry.media.durationMs > 0 &&
                        entry.listenedMs < entry.media.durationMs / 2
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { viewModel.play(entry) }
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            Instant.ofEpochMilli(entry.playedAt).atZone(zone).toLocalTime().format(timeFormat),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(72.dp),
                        )
                        CoverImage(
                            entry.media.artworkUrl,
                            null,
                            Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .padding(end = 4.dp),
                        ) {
                            Text(
                                entry.media.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                entry.media.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                formatDuration(entry.listenedMs),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            if (cutShort) {
                                Text(
                                    stringResource(R.string.timeline_cut_short),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
