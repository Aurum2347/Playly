package com.playly.player.ui.screens.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.playly.player.core.ErrorLog
import com.playly.player.data.db.ListeningDayTotal
import com.playly.player.data.db.ListeningSummary
import com.playly.player.data.db.ListeningTop
import com.playly.player.data.db.PlayHistoryDao
import com.playly.player.playback.PlaybackController
import com.playly.player.playback.PlaybackSource
import com.playly.player.ui.container
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

/** The period the statistics cover, ending today. */
enum class StatsPeriod(val days: Long?) { Week(7), Month(30), Year(365), All(null) }

/** One bar of the activity chart: a day, or a month for long periods. */
data class StatsBar(val label: String, val millis: Long, val isLast: Boolean)

data class StatsUiState(
    val period: StatsPeriod,
    val summary: ListeningSummary,
    val bars: List<StatsBar>,
    /** Average per day over the period (or since the first listening day for "All"). */
    val dailyAverageMs: Long,
    val top: List<ListeningTop>,
)

class StatsViewModel(private val history: PlayHistoryDao, private val playback: PlaybackController) : ViewModel() {
    private val _period = MutableStateFlow(StatsPeriod.Week)
    val period: StateFlow<StatsPeriod> = _period.asStateFlow()

    /** Null until the first load. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<StatsUiState?> = combine(_period, history.firstListeningDay().distinctUntilChanged()) { p, first -> p to first }
        .flatMapLatest { (p, first) ->
            val today = LocalDate.now().toEpochDay()
            val since = p.days?.let { today - it + 1 } ?: (first ?: today)
            combine(
                history.listeningSummary(since),
                history.listeningDays(since),
                history.listeningTop(since, TOP_LIMIT),
            ) { summary, days, top ->
                val spanDays = (today - since + 1).coerceAtLeast(1)
                StatsUiState(
                    period = p,
                    summary = summary,
                    bars = bars(p, since, today, days),
                    dailyAverageMs = summary.millis / spanDays,
                    top = top,
                )
            }
        }
        .map<StatsUiState, StatsUiState?> { it }
        .catch { error ->
            ErrorLog.e("PlaylyStats", "Statistics failed", error)
            emit(StatsUiState(_period.value, ListeningSummary(0, 0, 0), emptyList(), 0, emptyList()))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val nowPlayingId: StateFlow<Long?> = playback.state
        .map { it.nowPlaying?.trackId }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playback.state.value.nowPlaying?.trackId)

    fun select(period: StatsPeriod) {
        _period.value = period
    }

    fun play(top: List<ListeningTop>, index: Int) =
        playback.playTracks(top.map { it.track.id }, index, source = PlaybackSource(PlaybackSource.Kind.Recent))

    companion object {
        private const val TOP_LIMIT = 50
        val Factory = viewModelFactory {
            initializer { StatsViewModel(container.database.playHistoryDao(), container.playback) }
        }

        /** Days for a week or a month; months for a year or longer ("All" over two years: years). */
        internal fun bars(period: StatsPeriod, since: Long, today: Long, days: List<ListeningDayTotal>): List<StatsBar> {
            val byDay = days.associate { it.day to it.millis }
            return when (period) {
                StatsPeriod.Week, StatsPeriod.Month -> (since..today).map { day ->
                    val date = LocalDate.ofEpochDay(day)
                    val label = if (period == StatsPeriod.Week) weekday(date) else date.dayOfMonth.toString()
                    StatsBar(label, byDay[day] ?: 0L, day == today)
                }
                else -> {
                    val first = YearMonth.from(LocalDate.ofEpochDay(since))
                    val last = YearMonth.from(LocalDate.ofEpochDay(today))
                    val months = generateSequence(first) { it.plusMonths(1) }.takeWhile { !it.isAfter(last) }.toList()
                    val byMonth = days.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.day)) }.mapValues { (_, v) -> v.sumOf { it.millis } }
                    if (months.size <= 24) {
                        months.map { m -> StatsBar(monthLabel(m), byMonth[m] ?: 0L, m == last) }
                    } else {
                        (first.year..last.year).map { y ->
                            StatsBar(y.toString(), byMonth.filterKeys { it.year == y }.values.sum(), y == last.year)
                        }
                    }
                }
            }
        }

        private fun weekday(date: LocalDate): String =
            date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT_STANDALONE, java.util.Locale.getDefault())
                .replaceFirstChar { it.titlecase(java.util.Locale.getDefault()) }

        private fun monthLabel(month: YearMonth): String =
            month.month.getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, java.util.Locale.getDefault())
                .uppercase(java.util.Locale.getDefault())
    }
}
