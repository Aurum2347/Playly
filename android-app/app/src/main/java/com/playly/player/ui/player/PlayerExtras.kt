package com.playly.player.ui.player

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.playly.player.R
import com.playly.player.designsystem.components.KeepLtr
import com.playly.player.designsystem.components.PlaylyIconButton
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.playly.player.core.formatClock
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylySeekBar
import com.playly.player.designsystem.components.PlaylySheet
import com.playly.player.designsystem.components.SheetAction
import com.playly.player.playback.PlaybackSpeed
import com.playly.player.playback.SleepTimer
import com.playly.player.playback.SleepTimerRules
import kotlinx.coroutines.delay

/**
 * The player's bottom panel (spec §10): playback speed and sleep timer, each a labelled pill that
 * shows its current value ("1,25×", "12:34"), and the track's text (stage 8.2).
 */
@Composable
internal fun PlayerExtrasRow(
    /** Short screen: lower tiles. */
    compact: Boolean,
    speed: Float,
    sleepTimer: SleepTimer?,
    onLyrics: () -> Unit,
    onSpeed: () -> Unit,
    onSleepTimer: () -> Unit,
    equalizerOn: Boolean,
    onEqualizer: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val speedLabel = PlaybackSpeed.label(speed, locale)
    val remaining = rememberSleepRemaining(sleepTimer)
    val timerLabel = when (sleepTimer) {
        null -> stringResource(R.string.sleep_timer)
        SleepTimer.EndOfTrack -> stringResource(R.string.sleep_timer_end_of_track)
        is SleepTimer.At -> formatRemaining(remaining)
    }
    val timerDescription = when (sleepTimer) {
        null -> stringResource(R.string.sleep_timer)
        SleepTimer.EndOfTrack -> stringResource(R.string.sleep_timer_active_end)
        is SleepTimer.At -> stringResource(R.string.sleep_timer_remaining, formatRemaining(remaining))
    }
    val lyricsLabel = stringResource(R.string.lyrics_title)
    val speedText = if (PlaybackSpeed.isNormal(speed)) stringResource(R.string.player_speed) else speedLabel
    val eqLabel = stringResource(R.string.player_equalizer)
    val pills = listOf(
        ExtraPillSpec(R.drawable.ic_lyrics, lyricsLabel, false, stringResource(R.string.lyrics_open), onLyrics),
        ExtraPillSpec(R.drawable.ic_speed, speedText, !PlaybackSpeed.isNormal(speed), stringResource(R.string.player_speed_value, speedLabel), onSpeed),
        ExtraPillSpec(R.drawable.ic_bedtime, timerLabel, sleepTimer != null, timerDescription, onSleepTimer),
        ExtraPillSpec(
            R.drawable.ic_equalizer,
            eqLabel,
            equalizerOn,
            stringResource(if (equalizerOn) R.string.player_equalizer_on else R.string.player_equalizer_off),
            onEqualizer,
        ),
    )
    val measurer = rememberTextMeasurer()
    val style = PlaylyTheme.typography.caption
    val spacing = PlaylyTheme.spacing
    // Always one row. When a label does not fit its quarter (narrow pane, large font) that tile
    // shows only its icon; the full text stays in its description for TalkBack.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val tile = (constraints.maxWidth - with(LocalDensity.current) { (spacing.xs * 3 + spacing.xxs * 2 * 4).roundToPx() }) / 4
        val fits = pills.map { measurer.measure(it.label, style, maxLines = 1).size.width <= tile }
        val allFit = fits.all { it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            pills.forEachIndexed { i, pill ->
                // Mixed labels look uneven, so only a set value (speed, timer) keeps its text.
                val showLabel = allFit || (pill.active && fits[i])
                ExtraPill(pill, showLabel = showLabel, minHeight = if (compact || !allFit) 48.dp else 56.dp)
            }
        }
    }
}

private class ExtraPillSpec(
    @DrawableRes val icon: Int,
    val label: String,
    val active: Boolean,
    val description: String,
    val onClick: () -> Unit,
)

/** One tile of the panel: icon over a short label; bright on a soft fill when set. */
@Composable
private fun RowScope.ExtraPill(spec: ExtraPillSpec, showLabel: Boolean, minHeight: Dp) {
    val active = spec.active
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val tint by animateColorAsState(if (active) colors.textPrimary else colors.textMuted, motion.tint(), label = "extraTint")
    val fill by animateColorAsState(if (active) colors.selected else Color.Transparent, motion.tint(), label = "extraFill")
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = minHeight)
            .clip(PlaylyTheme.shapes.medium)
            .background(fill)
            .clickable(role = Role.Button, onClick = spec.onClick)
            .semantics(mergeDescendants = true) { contentDescription = spec.description }
            .padding(vertical = PlaylyTheme.spacing.xs, horizontal = PlaylyTheme.spacing.xxs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        PlaylyIcon(spec.icon, contentDescription = null, tint = tint, size = 22.dp)
        if (showLabel) {
            Spacer(Modifier.height(PlaylyTheme.spacing.xxs))
            Text(spec.label, style = PlaylyTheme.typography.caption, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Time left on a running timer, ticking once a second only while the screen is visible. The
 * service owns the timer; this only reads the shared elapsed-time clock.
 */
@Composable
internal fun rememberSleepRemaining(timer: SleepTimer?): Long {
    val at = timer as? SleepTimer.At ?: return 0L
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(at, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = SystemClock.elapsedRealtime()
                val left = at.remainingMs(now)
                if (left <= 0) break
                // Wake up right as the shown second changes.
                delay(left % 1000 + 1)
            }
        }
    }
    return at.remainingMs(now)
}

/** Rounded up, so the label never reads 0:00 while a second is still left. */
private fun formatRemaining(ms: Long): String = formatClock(((ms + 999) / 1000) * 1000)

/** What the sleep timer sheet can do; all of it goes to the playback service. */
internal class SleepTimerActions(
    val onStart: (minutes: Int) -> Unit,
    val onExtend: () -> Unit,
    val onEndOfTrack: () -> Unit,
    val onCancel: () -> Unit,
)

@Composable
private fun SheetHeading(text: String) {
    Text(
        text,
        style = PlaylyTheme.typography.sectionTitle,
        color = PlaylyTheme.colors.textPrimary,
        modifier = Modifier
            .padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.sm)
            .semantics { heading() },
    )
}

@Composable
private fun SheetHint(text: String) {
    Text(
        text,
        style = PlaylyTheme.typography.caption,
        color = PlaylyTheme.colors.textMuted,
        modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.sm),
    )
}

/**
 * Playback speed (stage 8.1): a slider from 0.5× to 2× in 0.05 steps, the PC version's presets
 * and "Normal speed". The slider applies on release, so a drag sends one change, not dozens.
 */
@Composable
internal fun SpeedSheet(speed: Float, onSpeed: (Float) -> Unit, onDismiss: () -> Unit) {
    val colors = PlaylyTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    var scrub by remember { mutableStateOf<Float?>(null) }
    // Holds the chosen value until the player reports it, so the label never jumps back.
    var pending by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(speed) { pending = null }
    val shown = scrub?.let(PlaybackSpeed::fromFraction) ?: pending ?: PlaybackSpeed.snap(speed)
    val label = PlaybackSpeed.label(shown, locale)
    // A tick as the slider passes normal speed.
    com.playly.player.designsystem.components.TickWhen(scrub != null && PlaybackSpeed.isNormal(shown))
    val choose: (Float) -> Unit = { value ->
        val snapped = PlaybackSpeed.snap(value)
        pending = snapped
        onSpeed(snapped)
    }
    PlaylySheet(onDismiss = onDismiss) { _ ->
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SheetHeading(stringResource(R.string.speed_sheet_title))
            Text(
                label,
                style = PlaylyTheme.typography.pageTitle.copy(fontSize = 32.sp, lineHeight = 38.sp),
                color = colors.textPrimary,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(PlaylyTheme.spacing.xs))
            PlaylySeekBar(
                fraction = PlaybackSpeed.fraction(shown),
                onScrub = { scrub = it },
                onSeek = { fraction ->
                    scrub = null
                    choose(PlaybackSpeed.fromFraction(fraction))
                },
                contentDescription = stringResource(R.string.speed_sheet_title),
                stateDescription = label,
                modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page),
            )
            // RTL: presets run slow to fast left to right, like the bar above.
            KeepLtr {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = PlaylyTheme.spacing.page - PlaylyTheme.spacing.xxs),
                    horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xxs),
                ) {
                    PlaybackSpeed.PRESETS.forEach { preset ->
                        val chosen = PlaybackSpeed.snap(preset) == shown
                        SpeedPreset(PlaybackSpeed.label(preset, locale), chosen, Modifier.weight(1f)) { choose(preset) }
                    }
                }
            }
            Spacer(Modifier.height(PlaylyTheme.spacing.sm))
            PlaylyButton(
                stringResource(R.string.speed_reset),
                onClick = { choose(PlaybackSpeed.NORMAL) },
                style = PlaylyButtonStyle.Secondary,
                enabled = !PlaybackSpeed.isNormal(shown),
                modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page),
            )
            SheetHint(stringResource(R.string.speed_hint))
            Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
        }
    }
}

@Composable
private fun SpeedPreset(label: String, chosen: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = PlaylyTheme.colors
    Box(
        modifier
            .heightIn(min = PlaylyTheme.spacing.minTouch)
            .clip(PlaylyTheme.shapes.pill)
            .background(if (chosen) colors.accent else colors.surfaceRaised)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = chosen },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = PlaylyTheme.typography.label, color = if (chosen) colors.onAccent else colors.textSecondary, maxLines = 1)
    }
}

/**
 * Sleep timer (stage 8.1): the running timer with "+10 min" and "Turn off", then the lengths
 * and "End of track". Choosing one closes the sheet; the pill in the player shows the countdown.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SleepTimerSheet(timer: SleepTimer?, actions: SleepTimerActions, onDismiss: () -> Unit) {
    PlaylySheet(onDismiss = onDismiss) { close ->
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SheetHeading(stringResource(R.string.sleep_timer))
            if (timer != null) {
                val remaining = rememberSleepRemaining(timer)
                val status = when (timer) {
                    SleepTimer.EndOfTrack -> stringResource(R.string.sleep_timer_active_end)
                    is SleepTimer.At -> stringResource(R.string.sleep_timer_active, formatRemaining(remaining))
                }
                Text(
                    status,
                    style = PlaylyTheme.typography.title,
                    color = PlaylyTheme.colors.textPrimary,
                    modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page),
                )
                Spacer(Modifier.height(PlaylyTheme.spacing.sm))
                // Wraps when "extend" + "cancel" are too long for one line (de, fi, ru...).
                FlowRow(
                    Modifier.padding(horizontal = PlaylyTheme.spacing.page),
                    horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
                ) {
                    if (timer is SleepTimer.At) {
                        PlaylyButton(
                            stringResource(R.string.sleep_timer_extend, SleepTimerRules.EXTEND_MINUTES),
                            onClick = actions.onExtend,
                            style = PlaylyButtonStyle.Secondary,
                            icon = R.drawable.ic_add,
                        )
                    }
                    PlaylyButton(
                        stringResource(R.string.sleep_timer_cancel),
                        onClick = { close(actions.onCancel) },
                        style = PlaylyButtonStyle.Secondary,
                        icon = R.drawable.ic_close,
                    )
                }
                Spacer(Modifier.height(PlaylyTheme.spacing.xs))
            }
            SleepTimerRules.PRESET_MINUTES.forEach { minutes ->
                SheetAction(R.drawable.ic_bedtime, pluralStringResource(R.plurals.sleep_timer_minutes, minutes, minutes), onClick = {
                    close { actions.onStart(minutes) }
                })
            }
            var customOpen by remember { mutableStateOf(false) }
            SheetAction(R.drawable.ic_timer, stringResource(R.string.sleep_timer_custom), onClick = { customOpen = !customOpen })
            if (customOpen) {
                SleepCustomPicker(onStart = { minutes -> close { actions.onStart(minutes) } })
            }
            SheetAction(R.drawable.ic_music_note, stringResource(R.string.sleep_timer_end_of_track), onClick = {
                close(actions.onEndOfTrack)
            })
            SheetHint(stringResource(R.string.sleep_timer_hint))
            Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
        }
    }
}

/**
 * "Custom" length (stage 2.1/8): minus / value / plus on the [SleepTimerRules.CUSTOM_STEP] grid,
 * then Start. Wraps onto two lines with a large font or a narrow sheet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SleepCustomPicker(onStart: (Int) -> Unit) {
    var minutes by rememberSaveable { mutableIntStateOf(SleepTimerRules.CUSTOM_DEFAULT) }
    val label = pluralStringResource(R.plurals.sleep_timer_minutes, minutes, minutes)
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlaylyIconButton(
                R.drawable.ic_minus,
                stringResource(R.string.sleep_timer_less),
                onClick = { minutes = SleepTimerRules.stepCustom(minutes, -1) },
                enabled = minutes > SleepTimerRules.CUSTOM_MIN,
            )
            Text(
                label,
                style = PlaylyTheme.typography.title,
                color = PlaylyTheme.colors.textPrimary,
                modifier = Modifier
                    .widthIn(min = 88.dp)
                    .padding(horizontal = PlaylyTheme.spacing.xs)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
            PlaylyIconButton(
                R.drawable.ic_add,
                stringResource(R.string.sleep_timer_more),
                onClick = { minutes = SleepTimerRules.stepCustom(minutes, 1) },
                enabled = minutes < SleepTimerRules.CUSTOM_MAX,
            )
        }
        PlaylyButton(
            stringResource(R.string.sleep_timer_start),
            onClick = { onStart(minutes) },
            icon = R.drawable.ic_bedtime,
        )
    }
}
