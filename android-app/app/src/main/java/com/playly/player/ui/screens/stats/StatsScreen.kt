package com.playly.player.ui.screens.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.playly.player.R
import com.playly.player.data.artwork.artwork
import com.playly.player.data.db.ListeningTop
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.EmptyState
import com.playly.player.designsystem.components.LoadingState
import com.playly.player.designsystem.components.MediaRow
import com.playly.player.designsystem.components.PlaylyChip
import com.playly.player.designsystem.components.PlaylyTopBar
import com.playly.player.designsystem.components.SectionHeader
import com.playly.player.ui.actions.LocalTrackActions
import com.playly.player.ui.actions.TrackTarget
import com.playly.player.ui.durationLabel
import com.playly.player.ui.player.LocalPlayerLauncher
import com.playly.player.ui.player.rememberListOrigin
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

/** Listening statistics: time, plays and the most played tracks for a period (desktop parity). */
@Composable
fun StatsScreen(onBack: () -> Unit, viewModel: StatsViewModel = viewModel(factory = StatsViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val period by viewModel.period.collectAsStateWithLifecycle()
    val nowPlayingId by viewModel.nowPlayingId.collectAsStateWithLifecycle()
    val launcher = LocalPlayerLauncher.current
    val actions = LocalTrackActions.current
    Column(Modifier.fillMaxSize()) {
        PlaylyTopBar(title = stringResource(R.string.stats_title), onBack = onBack)
        PeriodChips(period, viewModel::select)
        val current = state
        when {
            current == null -> LoadingState(stringResource(R.string.state_loading_library))
            current.summary.plays == 0 -> EmptyState(
                icon = R.drawable.ic_stats,
                title = stringResource(R.string.stats_empty_title),
                message = stringResource(R.string.stats_empty_message),
            )
            else -> {
                val listState = rememberLazyListState()
                val origins = rememberListOrigin(listState)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().then(origins.modifier),
                    contentPadding = PaddingValues(bottom = PlaylyTheme.spacing.md),
                ) {
                    item(key = "summary", contentType = "summary") { SummaryCard(current) }
                    item(key = "chart", contentType = "chart") { ActivityChart(current.bars) }
                    item(key = "topHeader", contentType = "header") { SectionHeader(stringResource(R.string.stats_top)) }
                    itemsIndexed(current.top, key = { _, row -> row.track.id }, contentType = { _, _ -> "track" }) { index, row ->
                        TopRow(
                            rank = index + 1,
                            row = row,
                            isActive = row.track.id == nowPlayingId,
                            onClick = {
                                viewModel.play(current.top, index)
                                launcher.trackStarted(origins.of(row.track.id))
                            },
                            onMore = actions?.let { a ->
                                {
                                    val subtitle = row.track.artist?.takeIf { it.isNotBlank() }
                                    a.open(TrackTarget(row.track.id, row.track.title, subtitle, row.track.artwork()))
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodChips(selected: StatsPeriod, onSelect: (StatsPeriod) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = PlaylyTheme.spacing.page),
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
    ) {
        StatsPeriod.entries.forEach { p ->
            PlaylyChip(label = stringResource(p.label()), selected = p == selected, onClick = { onSelect(p) })
        }
    }
}

private fun StatsPeriod.label() = when (this) {
    StatsPeriod.Week -> R.string.stats_period_week
    StatsPeriod.Month -> R.string.stats_period_month
    StatsPeriod.Year -> R.string.stats_period_year
    StatsPeriod.All -> R.string.stats_period_all
}

@Composable
private fun SummaryCard(state: StatsUiState) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.page, vertical = spacing.sm)
            .clip(PlaylyTheme.shapes.card)
            .background(colors.surface)
            .border(1.dp, colors.borderSoft, PlaylyTheme.shapes.card)
            .padding(spacing.md),
    ) {
        Text(stringResource(R.string.stats_listened).uppercase(), style = PlaylyTheme.typography.overline, color = colors.textMuted)
        Spacer(Modifier.height(spacing.xxs))
        Text(durationLabel(state.summary.millis), style = PlaylyTheme.typography.display, color = colors.textPrimary)
        Spacer(Modifier.height(spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Figure(
                value = state.summary.plays.toString(),
                caption = pluralStringResource(R.plurals.stats_plays_caption, state.summary.plays),
                modifier = Modifier.weight(1f),
            )
            Figure(
                value = state.summary.tracks.toString(),
                caption = pluralStringResource(R.plurals.stats_tracks_caption, state.summary.tracks),
                modifier = Modifier.weight(1f),
            )
            Figure(
                value = durationLabel(state.dailyAverageMs),
                caption = stringResource(R.string.stats_per_day),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Figure(value: String, caption: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = PlaylyTheme.typography.sectionTitle, color = PlaylyTheme.colors.textPrimary, maxLines = 2)
        Text(caption, style = PlaylyTheme.typography.caption, color = PlaylyTheme.colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Bars for each day or month; the current one in the accent colour, labels thinned to fit. */
@Composable
private fun ActivityChart(bars: List<StatsBar>) {
    if (bars.isEmpty()) return
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    val measurer = rememberTextMeasurer()
    val labelStyle = PlaylyTheme.typography.caption.copy(color = colors.textMuted, textAlign = TextAlign.Center)
    val busiest = bars.maxBy { it.millis }
    val description = stringResource(R.string.stats_chart_description, busiest.label, durationLabel(busiest.millis))
    Column(Modifier.padding(horizontal = spacing.page, vertical = spacing.sm)) {
        Text(stringResource(R.string.stats_activity), style = PlaylyTheme.typography.sectionTitle, color = colors.textPrimary)
        Spacer(Modifier.height(spacing.sm))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .semantics { contentDescription = description },
        ) {
            val labels = bars.map { measurer.measure(it.label, labelStyle) }
            val labelHeight = labels.maxOf { it.size.height }.toFloat()
            val gap = 6.dp.toPx()
            val chartHeight = size.height - labelHeight - gap
            val slot = size.width / bars.size
            val barWidth = (slot * 0.62f).coerceAtMost(28.dp.toPx())
            val max = busiest.millis.coerceAtLeast(1L).toFloat()
            val radius = CornerRadius((barWidth / 2).coerceAtMost(4.dp.toPx()))
            val widest = labels.maxOf { it.size.width }.toFloat() + 4.dp.toPx()
            // Every n-th label so they never overlap; the current bar always gets its label.
            val step = kotlin.math.ceil(widest / slot).toInt().coerceAtLeast(1)
            bars.forEachIndexed { i, bar ->
                val centre = slot * i + slot / 2
                val left = centre - barWidth / 2
                // An empty day still shows a stub so the timeline reads as continuous.
                val h = (bar.millis / max * chartHeight).coerceAtLeast(2.dp.toPx())
                drawRoundRect(
                    color = if (bar.isLast) colors.accent else colors.textFaint.copy(alpha = if (bar.millis > 0) 0.75f else 0.3f),
                    topLeft = Offset(left, chartHeight - h),
                    size = Size(barWidth, h),
                    cornerRadius = radius,
                )
                val showLabel = bar.isLast || ((bars.size - 1 - i) % step == 0 && bars.size - 1 - i >= step)
                if (showLabel) {
                    val text = labels[i]
                    drawText(text, topLeft = Offset(centre - text.size.width / 2f, chartHeight + gap))
                }
            }
        }
    }
}

@Composable
private fun TopRow(rank: Int, row: ListeningTop, isActive: Boolean, onClick: () -> Unit, onMore: (() -> Unit)?) {
    val artist = row.track.artist?.takeIf { it.isNotBlank() } ?: stringResource(R.string.unknown_artist)
    val plays = pluralStringResource(R.plurals.stats_plays, row.plays, row.plays)
    MediaRow(
        title = row.track.title,
        subtitle = stringResource(R.string.summary_separator, artist, plays),
        trailingText = durationLabel(row.millis),
        artwork = row.track.artwork(),
        isActive = isActive,
        onClick = onClick,
        onMore = onMore,
        leading = {
            Text(
                rank.toString(),
                style = PlaylyTheme.typography.label,
                color = if (rank <= 3) PlaylyTheme.colors.textPrimary else PlaylyTheme.colors.textMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.widthIn(min = 24.dp).align(Alignment.CenterVertically),
            )
        },
    )
}
