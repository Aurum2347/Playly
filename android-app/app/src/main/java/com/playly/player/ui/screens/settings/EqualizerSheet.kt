package com.playly.player.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.KeepLtr
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyChip
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylySheet
import com.playly.player.designsystem.components.PlaylySwitch
import com.playly.player.playback.audio.Equalizer

/** What the equaliser sheet can change; all of it goes to the settings store. */
internal class EqualizerActions(
    val onEnabled: (Boolean) -> Unit,
    val onPreset: (String) -> Unit,
    val onBands: (Map<Int, Float>) -> Unit,
    val onReset: () -> Unit,
)

/**
 * Equaliser: on/off, the graph (live spectrum, response curve, a handle per band), presets,
 * and the 15 sliders folded under "Fine tuning" for exact values and TalkBack. The sound
 * changes once, when the finger lifts.
 */
@Composable
internal fun EqualizerSheet(sound: SoundSettingsUi, actions: EqualizerActions, onDismiss: () -> Unit) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val locale = LocalConfiguration.current.locales[0]
    var scrub by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    var fineTune by rememberSaveable { mutableStateOf(false) }
    // Released values until the store reports them, so a handle never jumps back for a moment.
    val pending = remember { mutableStateMapOf<Int, Float>() }
    LaunchedEffect(sound.eqGains) { pending.clear() }
    val shown = sound.eqGains.mapIndexed { band, g -> scrub?.takeIf { it.first == band }?.second ?: pending[band] ?: g }
    val set: (Map<Int, Float>) -> Unit = { bands ->
        scrub = null
        pending.putAll(bands)
        actions.onBands(bands)
    }
    PlaylySheet(onDismiss = onDismiss) { _ ->
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(
                Modifier.padding(start = PlaylyTheme.spacing.page, end = PlaylyTheme.spacing.md, top = PlaylyTheme.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.eq_title),
                    style = PlaylyTheme.typography.sectionTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                val enabledLabel = stringResource(R.string.eq_enabled)
                Box(
                    Modifier
                        .heightIn(min = PlaylyTheme.spacing.minTouch)
                        .toggleable(value = sound.eqEnabled, role = Role.Switch, onValueChange = actions.onEnabled)
                        .semantics { contentDescription = enabledLabel }
                        .padding(horizontal = PlaylyTheme.spacing.xs),
                    contentAlignment = Alignment.Center,
                ) { PlaylySwitch(checked = sound.eqEnabled) }
            }
            // RTL: frequencies run low to high left to right, as on every EQ.
            KeepLtr {
                EqualizerGraph(
                    gains = shown,
                    enabled = sound.eqEnabled,
                    onSet = set,
                    modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page),
                )
            }
            Spacer(Modifier.height(PlaylyTheme.spacing.xs))
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = PlaylyTheme.spacing.page),
                horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
            ) {
                (Equalizer.PRESETS.map { it.id } + Equalizer.CUSTOM).forEach { id ->
                    PlaylyChip(stringResource(eqPresetLabel(id)), selected = sound.eqPreset == id, onClick = { actions.onPreset(id) })
                }
            }
            Row(
                Modifier.padding(horizontal = PlaylyTheme.spacing.page - PlaylyTheme.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FineTuneToggle(open = fineTune, onToggle = { fineTune = !fineTune }, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.weight(1f))
                PlaylyButton(
                    stringResource(R.string.eq_reset),
                    onClick = actions.onReset,
                    style = PlaylyButtonStyle.Text,
                    enabled = sound.eqGains.any { it != 0f },
                )
            }
            AnimatedVisibility(
                visible = fineTune,
                enter = if (motion.reduced) fadeIn(motion.fade()) else expandVertically(motion.expand()) + fadeIn(motion.fade(PlaylyMotion.DURATION_MEDIUM)),
                exit = if (motion.reduced) fadeOut(motion.fade()) else shrinkVertically(motion.exit()) + fadeOut(motion.fade()),
            ) {
                // RTL: band sliders keep the graph's left-to-right gain axis.
                KeepLtr {
                    Column {
                        Equalizer.BANDS.forEachIndexed { band, freq ->
                            EqBandRow(
                                freq = freq,
                                gain = shown[band],
                                locale = locale,
                                onScrub = { scrub = band to it },
                                onSet = { value -> set(mapOf(band to value)) },
                            )
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.eq_graph_hint),
                style = PlaylyTheme.typography.caption,
                color = colors.textMuted,
                modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.sm),
            )
            Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
        }
    }
}

/** "Fine tuning" with a chevron that turns when the sliders are open. */
@Composable
private fun FineTuneToggle(open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = PlaylyTheme.colors
    val turn by animateFloatAsState(if (open) 180f else 0f, PlaylyTheme.motion.standard(), label = "fineTuneChevron")
    val state = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    Row(
        modifier
            .heightIn(min = PlaylyTheme.spacing.minTouch)
            .clip(PlaylyTheme.shapes.pill)
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = state }
            .padding(horizontal = PlaylyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // One line, and the chevron stays visible however long the label (ka, kk, fi...).
        Text(
            stringResource(R.string.eq_fine_tune),
            style = PlaylyTheme.typography.button,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        PlaylyIcon(
            R.drawable.ic_expand_more,
            contentDescription = null,
            tint = colors.textSecondary,
            size = 18.dp,
            modifier = Modifier.graphicsLayer { rotationZ = turn },
        )
    }
}
