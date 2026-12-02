package com.playly.player.ui.player

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.core.formatClock
import com.playly.player.data.db.TrackEntity
import com.playly.player.data.library.DetailUnits
import com.playly.player.data.library.TrackDetailsFormat
import com.playly.player.data.library.TrackFacts
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.appear
import com.playly.player.ui.PlaylySnackbarHost
import com.playly.player.ui.actions.TrackCopy
import com.playly.player.ui.showNow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private sealed interface FactsState {
    data object Pending : FactsState
    data class Ready(val facts: TrackFacts?) : FactsState
}

/**
 * The track details card (2.1 stage 5): the hero, the file tiles, the listening tiles and the
 * path. A wide landscape window puts the hero on the left and the data on the right. The sheet
 * window covers the app's toasts, so the copy confirmation (below Android 13 only) shows in a
 * toast host of its own here.
 */
@Composable
internal fun TrackDetailsCard(track: TrackEntity, loadFacts: suspend (TrackEntity) -> TrackFacts?) {
    val state by produceState<FactsState>(FactsState.Pending, track.id) { value = FactsState.Ready(loadFacts(track)) }
    val configuration = LocalConfiguration.current
    val spacing = PlaylyTheme.spacing
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toasts = remember { SnackbarHostState() }
    val copiedText = stringResource(R.string.copy_done)
    val failedText = stringResource(R.string.copy_failed)
    val path = TrackDetailsFormat.path(track.folderPath, track.fileName)
    val onCopy: () -> Unit = {
        val copied = TrackCopy.toClipboard(context, path)
        if (TrackCopy.ownToast(Build.VERSION.SDK_INT, copied)) {
            scope.launch { toasts.showNow(if (copied) copiedText else failedText) }
        }
    }
    val twoPane = configuration.screenWidthDp > configuration.screenHeightDp && configuration.screenWidthDp >= TWO_PANE_MIN_WIDTH_DP
    val ready = state as? FactsState.Ready
    Box(Modifier.fillMaxWidth()) {
        if (twoPane) {
            Row(Modifier.fillMaxWidth().padding(horizontal = spacing.page), horizontalArrangement = Arrangement.spacedBy(spacing.lg)) {
                DetailsHero(track, Modifier.weight(HERO_WEIGHT).verticalScroll(rememberScrollState()))
                Column(Modifier.weight(1f - HERO_WEIGHT).verticalScroll(rememberScrollState())) {
                    DetailsBody(track, ready, path, onCopy)
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = spacing.page)) {
                DetailsHero(track, Modifier.fillMaxWidth())
                Spacer(Modifier.height(spacing.md))
                DetailsBody(track, ready, path, onCopy)
            }
        }
        PlaylySnackbarHost(toasts, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun DetailsBody(track: TrackEntity, ready: FactsState.Ready?, path: String, onCopy: () -> Unit) {
    val motion = PlaylyTheme.motion
    if (!track.isAvailable) {
        Text(
            stringResource(R.string.details_unavailable),
            style = PlaylyTheme.typography.subtitle,
            color = PlaylyTheme.colors.textSecondary,
            modifier = Modifier.padding(bottom = PlaylyTheme.spacing.sm),
        )
    }
    // The file is probed off the main thread; the tiles come in together once it is read.
    if (ready == null) {
        Spacer(Modifier.height(PlaylyTheme.spacing.xxxl))
        return
    }
    val locale = LocalConfiguration.current.locales[0]
    val units = detailUnits()
    val fileTiles = fileTiles(track, ready.facts, units, locale)
    val statTiles = statTiles(ready.facts, units, locale)
    DetailTileGrid(fileTiles, minTileWidth = FILE_TILE_MIN, maxColumns = 3, firstIndex = 0)
    DetailsSectionTitle(stringResource(R.string.details_stats_title), Modifier.appear(motion, delayMs = fileTiles.size * STAGGER_MS))
    DetailTileGrid(statTiles, minTileWidth = STAT_TILE_MIN, maxColumns = 3, firstIndex = fileTiles.size + 1)
    Spacer(Modifier.height(PlaylyTheme.spacing.md))
    DetailsPathCard(path, onCopy, Modifier.appear(motion, delayMs = (fileTiles.size + statTiles.size + 1) * STAGGER_MS))
}

@Composable
private fun fileTiles(track: TrackEntity, facts: TrackFacts?, units: DetailUnits, locale: Locale): List<DetailTile> {
    val audio = facts?.audio
    val format = TrackDetailsFormat.format(track.fileName, track.mimeType, audio?.codecMime)
    val channels = when (val n = audio?.channels) {
        null -> null
        1 -> stringResource(R.string.details_channels_mono)
        2 -> stringResource(R.string.details_channels_stereo)
        else -> stringResource(R.string.details_channels_many, n)
    }
    val average = if (audio?.bitrateEstimated == true) stringResource(R.string.details_average) else null
    return listOf(
        DetailTile(R.drawable.ic_music_note, stringResource(R.string.details_field_format), format.format, format.codec),
        DetailTile(R.drawable.ic_equalizer, stringResource(R.string.details_field_bitrate), TrackDetailsFormat.bitrate(audio?.bitrateBps, units, locale), average),
        DetailTile(R.drawable.ic_speed, stringResource(R.string.details_tile_quality), TrackDetailsFormat.quality(audio?.sampleRateHz, audio?.bitsPerSample, units, locale), channels),
        DetailTile(R.drawable.ic_timer, stringResource(R.string.details_field_duration), track.durationMs.takeIf { it > 0 }?.let { formatClock(it) }),
        DetailTile(R.drawable.ic_description, stringResource(R.string.details_field_size), TrackDetailsFormat.size(track.sizeBytes, units, locale)),
    )
}

@Composable
private fun statTiles(facts: TrackFacts?, units: DetailUnits, locale: Locale): List<DetailTile> {
    val stats = facts?.stats
    val today = remember { LocalDate.now().toEpochDay() }
    val dates = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    return listOf(
        DetailTile(R.drawable.ic_play, stringResource(R.string.details_stat_plays), stats?.plays?.toString()),
        DetailTile(R.drawable.ic_stats, stringResource(R.string.details_stat_listened), stats?.let { TrackDetailsFormat.listened(it.listenedMs, units, locale) }),
        DetailTile(R.drawable.ic_restore, stringResource(R.string.details_stat_last), TrackDetailsFormat.lastPlayed(stats?.lastDay, today, units) { dates.format(it) }),
    )
}

@Composable
private fun detailUnits(): DetailUnits = DetailUnits(
    kbps = stringResource(R.string.details_kbps),
    khz = stringResource(R.string.details_khz),
    bits = stringResource(R.string.details_bits),
    bytes = stringResource(R.string.details_size_b),
    kilobytes = stringResource(R.string.details_size_kb),
    megabytes = stringResource(R.string.details_size_mb),
    gigabytes = stringResource(R.string.details_size_gb),
    hoursMinutes = stringResource(R.string.details_hours_minutes),
    hours = stringResource(R.string.details_hours),
    minutes = stringResource(R.string.details_minutes),
    seconds = stringResource(R.string.details_seconds),
    today = stringResource(R.string.details_today),
    yesterday = stringResource(R.string.details_yesterday),
)

private const val TWO_PANE_MIN_WIDTH_DP = 560
private const val HERO_WEIGHT = 0.42f
private val FILE_TILE_MIN = 140.dp
private val STAT_TILE_MIN = 96.dp
