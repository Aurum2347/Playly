package com.playly.player.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.settings.AccentColors
import com.playly.player.data.settings.AccentGradient
import com.playly.player.data.settings.AccentLibrary
import com.playly.player.data.settings.AccentPreset
import com.playly.player.designsystem.withAccent
import com.playly.player.designsystem.AngledGradient
import com.playly.player.designsystem.LocalPlaylyColors
import com.playly.player.designsystem.PlaylyColors
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.accentPaint
import com.playly.player.designsystem.components.AngleDial
import com.playly.player.designsystem.components.ArtworkPlaceholder
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyChip
import com.playly.player.designsystem.components.PlaylyColorPicker
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylyPlayButton
import com.playly.player.designsystem.components.PlaylySeekBar
import com.playly.player.designsystem.components.PlaylySheet
import com.playly.player.designsystem.components.PlaylySwitch
import com.playly.player.designsystem.gradientBrush

/** What the accent sheet edits: one colour, or a gradient of 2–3 colours at an angle. */
data class AccentDraft(val color: Int, val gradient: AccentGradient?) {
    /** Every colour text must read on. */
    val fills: List<Int> get() = gradient?.colors ?: listOf(color)
}

/** [colors] with the accent of [draft], text on it chosen for the worst of its colours. */
fun PlaylyColors.withAccent(draft: AccentDraft): PlaylyColors = withAccent(
    stops = (draft.gradient?.colors ?: listOf(draft.color)).map { Color(it) },
    angle = draft.gradient?.angle ?: 0f,
    onAccent = Color(AccentColors.textOn(draft.fills)),
)

/** Plain colours of the presets, for pickers elsewhere (the solid background). */
val AccentPresets: List<Int> = AccentLibrary.solid.map { it.color }

private val IntListSaver = listSaver<List<Int>, Int>(save = { it }, restore = { it })

/**
 * The accent editor (2.1): a live preview on top, then the presets (colours, gradients), and
 * the custom picker folded under "Custom colour". Nothing is saved until "Save"; the draft
 * survives rotation.
 */
@Composable
fun AccentSheet(current: AccentDraft, onSave: (AccentDraft) -> Unit, onDismiss: () -> Unit) {
    var useGradient by rememberSaveable { mutableStateOf(current.gradient != null) }
    var color by rememberSaveable { mutableIntStateOf(current.color) }
    var stops by rememberSaveable(stateSaver = IntListSaver) {
        mutableStateOf(current.gradient?.colors ?: listOf(current.color, AccentSheetRules.companion(current.color)))
    }
    var editing by rememberSaveable { mutableIntStateOf(0) }
    var angle by rememberSaveable { mutableFloatStateOf(current.gradient?.angle ?: AccentSheetRules.DEFAULT_ANGLE) }
    var customOpen by rememberSaveable { mutableStateOf(AccentLibrary.find(current.color, current.gradient) == null) }
    val draft = if (useGradient) AccentDraft(stops.first(), AccentGradient(stops, angle)) else AccentDraft(color, null)

    fun pick(preset: AccentPreset) {
        val g = preset.gradient
        if (g != null) {
            stops = g.colors
            angle = g.angle
            editing = 0
            useGradient = true
        } else {
            color = preset.color
            useGradient = false
        }
    }

    val motion = PlaylyTheme.motion
    val spacing = PlaylyTheme.spacing
    PlaylySheet(onDismiss = onDismiss) { close ->
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= WIDE
            val controls: @Composable ColumnScope.() -> Unit = {
                PresetGroup(stringResource(R.string.accent_presets_solid), AccentLibrary.solid, draft, ::pick)
                PresetGroup(stringResource(R.string.accent_presets_gradient), AccentLibrary.gradients, draft, ::pick)
                CustomHeader(open = customOpen, onToggle = { customOpen = !customOpen })
                AnimatedVisibility(
                    visible = customOpen,
                    enter = if (motion.reduced) fadeIn(motion.fade()) else expandVertically(motion.expand()) + fadeIn(motion.fade(PlaylyMotion.DURATION_MEDIUM)),
                    exit = if (motion.reduced) fadeOut(motion.fade()) else shrinkVertically(motion.exit()) + fadeOut(motion.fade()),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                        ModeChips(useGradient) { gradient ->
                            if (gradient && !useGradient) {
                                // Start the gradient from the colour picked so far.
                                stops = listOf(color) + stops.drop(1)
                                editing = 0
                            }
                            if (!gradient && useGradient) color = stops[editing.coerceIn(stops.indices)]
                            useGradient = gradient
                        }
                        AnimatedContent(
                            targetState = useGradient,
                            transitionSpec = { fadeIn(motion.fade()) togetherWith fadeOut(motion.fade()) },
                            label = "accentMode",
                        ) { gradient ->
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                                if (gradient) {
                                    StopsRow(
                                        stops = stops,
                                        editing = editing,
                                        onEdit = { editing = it },
                                        onAdd = {
                                            stops = stops + AccentSheetRules.companion(stops.last())
                                            editing = stops.lastIndex
                                        },
                                        onRemove = {
                                            stops = stops.filterIndexed { i, _ -> i != editing }
                                            editing = editing.coerceAtMost(stops.lastIndex)
                                        },
                                    )
                                    PlaylyColorPicker(
                                        color = stops[editing.coerceIn(stops.indices)],
                                        onColor = { c -> stops = stops.mapIndexed { i, old -> if (i == editing) c else old } },
                                        presets = emptyList(),
                                    )
                                    Text(stringResource(R.string.accent_angle), style = PlaylyTheme.typography.caption, color = PlaylyTheme.colors.textMuted)
                                    AngleDial(
                                        angle = angle,
                                        onAngle = { angle = it },
                                        preview = stops.map { Color(it) },
                                        modifier = Modifier.align(Alignment.CenterHorizontally),
                                    )
                                } else {
                                    PlaylyColorPicker(color = color, onColor = { color = it }, presets = emptyList())
                                }
                            }
                        }
                    }
                }
                if (AccentColors.lowContrast(draft.fills)) ContrastNote()
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = spacing.page)) {
                SheetHeader(
                    canReset = !AccentLibrary.isDefault(draft.color, draft.gradient),
                    onReset = { pick(AccentLibrary.DEFAULT) },
                )
                if (wide) {
                    // Landscape / tablets: preview beside the controls, each scrolling on its own.
                    Row(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(spacing.xl)) {
                        Column(Modifier.weight(0.42f).verticalScroll(rememberScrollState())) { AccentPreview(draft) }
                        Column(
                            Modifier.weight(0.58f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(spacing.md),
                            content = controls,
                        )
                    }
                } else {
                    // The preview stays in sight while the controls scroll under it.
                    AccentPreview(draft)
                    Spacer(Modifier.height(spacing.md))
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                        content = controls,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
                ) {
                    PlaylyButton(stringResource(R.string.action_cancel), { close {} }, style = PlaylyButtonStyle.Text)
                    PlaylyButton(stringResource(R.string.action_save), { close { onSave(draft) } })
                }
            }
        }
    }
}

/** Title, with "Reset" (to the monochrome accent) on the right. */
@Composable
private fun SheetHeader(canReset: Boolean, onReset: () -> Unit) {
    val resetLabel = stringResource(R.string.accent_reset_description)
    Row(
        Modifier.fillMaxWidth().padding(bottom = PlaylyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.accent_sheet_title),
            style = PlaylyTheme.typography.sectionTitle,
            color = PlaylyTheme.colors.textPrimary,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        PlaylyButton(
            text = stringResource(R.string.action_reset),
            onClick = onReset,
            style = PlaylyButtonStyle.Text,
            icon = R.drawable.ic_restore,
            enabled = canReset,
            modifier = Modifier.semantics { contentDescription = resetLabel },
        )
    }
}

/** Display name of a preset, by its key. */
@Composable
internal fun accentPresetName(key: String): String = stringResource(
    when (key) {
        "neutral" -> R.string.accent_preset_neutral
        "silver" -> R.string.accent_preset_silver
        "sand" -> R.string.accent_preset_sand
        "blue" -> R.string.accent_preset_blue
        "sky" -> R.string.accent_preset_sky
        "teal" -> R.string.accent_preset_teal
        "mint" -> R.string.accent_preset_mint
        "sage" -> R.string.accent_preset_sage
        "lime" -> R.string.accent_preset_lime
        "lemon" -> R.string.accent_preset_lemon
        "amber" -> R.string.accent_preset_amber
        "orange" -> R.string.accent_preset_orange
        "coral" -> R.string.accent_preset_coral
        "rose" -> R.string.accent_preset_rose
        "pink" -> R.string.accent_preset_pink
        "orchid" -> R.string.accent_preset_orchid
        "violet" -> R.string.accent_preset_violet
        "indigo" -> R.string.accent_preset_indigo
        "chrome" -> R.string.accent_preset_chrome
        "sunset" -> R.string.accent_preset_sunset
        "aurora" -> R.string.accent_preset_aurora
        "ocean" -> R.string.accent_preset_ocean
        "lilac" -> R.string.accent_preset_lilac
        else -> R.string.accent_preset_ember
    },
)

/** A titled set of preset swatches that wraps to the width (more rows with a large font). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetGroup(title: String, presets: List<AccentPreset>, draft: AccentDraft, onPick: (AccentPreset) -> Unit) {
    val colors = PlaylyTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs)) {
        Text(title, style = PlaylyTheme.typography.caption, color = colors.textMuted, modifier = Modifier.semantics { heading() })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xxs)) {
            presets.forEach { preset ->
                val chosen = preset.matches(draft.color, draft.gradient)
                val name = accentPresetName(preset.key)
                val label = if (preset.gradient != null) stringResource(R.string.accent_preset_gradient_n, name) else name
                PresetSwatch(preset, chosen, label) { onPick(preset) }
            }
        }
    }
}

@Composable
private fun PresetSwatch(preset: AccentPreset, chosen: Boolean, label: String, onClick: () -> Unit) {
    val colors = PlaylyTheme.colors
    val fill: Brush = preset.gradient?.let { g -> AngledGradient(g.colors.map { Color(it) }, g.angle) } ?: SolidColor(Color(preset.color))
    val ring by animateFloatAsState(if (chosen) 1f else 0f, PlaylyTheme.motion.standard(), label = "presetRing")
    Box(
        Modifier
            .size(PlaylyTheme.spacing.minTouch)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.RadioButton
                selected = chosen
                contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(38.dp)) {
            val r = size.minDimension / 2
            if (ring > 0f) drawCircle(colors.textPrimary.copy(alpha = ring), r)
            drawCircle(colors.surface, r - 2.dp.toPx() * ring)
            drawCircle(fill, r - 1.dp.toPx() - 3.dp.toPx() * ring)
        }
        if (chosen) {
            PlaylyIcon(
                R.drawable.ic_check,
                contentDescription = null,
                tint = Color(AccentColors.textOn(preset.fills)),
                size = 16.dp,
            )
        }
    }
}

/** "Custom colour": folds the picker, HEX field and gradient controls away. */
@Composable
private fun CustomHeader(open: Boolean, onToggle: () -> Unit) {
    val colors = PlaylyTheme.colors
    val turn by animateFloatAsState(if (open) 180f else 0f, PlaylyTheme.motion.standard(), label = "customChevron")
    val title = stringResource(R.string.accent_custom)
    val state = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = PlaylyTheme.spacing.minTouch)
            .clip(PlaylyTheme.shapes.small)
            .background(colors.element)
            .clickable(onClick = onToggle)
            .padding(horizontal = PlaylyTheme.spacing.md, vertical = PlaylyTheme.spacing.xs)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = title
                stateDescription = state
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
    ) {
        PlaylyIcon(R.drawable.ic_edit, contentDescription = null, tint = colors.textSecondary, size = 20.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = PlaylyTheme.typography.body, color = colors.textPrimary)
            Text(stringResource(R.string.accent_custom_hint), style = PlaylyTheme.typography.caption, color = colors.textMuted)
        }
        PlaylyIcon(R.drawable.ic_expand_more, contentDescription = null, tint = colors.textSecondary, size = 22.dp, modifier = Modifier.rotate(turn))
    }
}

/** Fake controls in the draft accent; TalkBack hears one line for the whole block. */
@Composable
private fun AccentPreview(draft: AccentDraft) {
    val base = PlaylyTheme.colors
    val previewColors = remember(draft, base) { base.withAccent(draft) }
    val description = stringResource(R.string.accent_preview)
    CompositionLocalProvider(LocalPlaylyColors provides previewColors) {
        val colors = PlaylyTheme.colors
        Column(
            Modifier
                .fillMaxWidth()
                .clip(PlaylyTheme.shapes.medium)
                .background(colors.surface)
                .border(1.dp, colors.borderSoft, PlaylyTheme.shapes.medium)
                .padding(PlaylyTheme.spacing.md)
                .clearAndSetSemantics { contentDescription = description },
            verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
        ) {
            // Mini-player.
            Column(Modifier.fillMaxWidth().clip(PlaylyTheme.shapes.small).background(colors.surfaceRaised)) {
                Row(
                    Modifier.padding(PlaylyTheme.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
                ) {
                    ArtworkPlaceholder(size = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.accent_preview_title), style = PlaylyTheme.typography.title, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.accent_preview_artist), style = PlaylyTheme.typography.subtitle, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    PlaylyPlayButton(showPlay = false, onClick = {}, size = 40.dp, contentDescription = "")
                }
                Box(Modifier.fillMaxWidth().height(2.dp).background(colors.track)) {
                    Box(Modifier.fillMaxWidth(0.42f).height(2.dp).background(colors.accentPaint))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm)) {
                PlaylyButton(stringResource(R.string.accent_preview_button), {})
                PlaylySwitch(checked = true)
                PlaylyChip(stringResource(R.string.accent_preview_chip), selected = true, onClick = {})
            }
            PlaylySeekBar(0.6f, {}, {}, "", "")
        }
    }
}

@Composable
private fun ModeChips(gradient: Boolean, onMode: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs)) {
        PlaylyChip(stringResource(R.string.accent_mode_color), selected = !gradient, onClick = { onMode(false) })
        PlaylyChip(stringResource(R.string.accent_mode_gradient), selected = gradient, onClick = { onMode(true) })
    }
}

/** The gradient's colours; the outlined one is the one the picker edits. */
@Composable
internal fun StopsRow(stops: List<Int>, editing: Int, onEdit: (Int) -> Unit, onAdd: () -> Unit, onRemove: () -> Unit) {
    val colors = PlaylyTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs)) {
        Text(stringResource(R.string.accent_stops), style = PlaylyTheme.typography.caption, color = colors.textMuted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs)) {
            // The gradient itself as a bar.
            Canvas(Modifier.width(72.dp).height(28.dp).clip(PlaylyTheme.shapes.pill)) {
                drawRect(gradientBrush(stops.map { Color(it) }, 0f, size))
            }
            stops.forEachIndexed { i, stop ->
                val chosen = i == editing
                val label = stringResource(R.string.accent_stop_n, i + 1, AccentColors.toHex(stop))
                Box(
                    Modifier
                        .size(PlaylyTheme.spacing.minTouch)
                        .clip(CircleShape)
                        .clickable { onEdit(i) }
                        .semantics {
                            role = Role.Tab
                            selected = chosen
                            contentDescription = label
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(if (chosen) 34.dp else 30.dp)
                            .border(2.dp, if (chosen) colors.textPrimary else Color.Transparent, CircleShape)
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(Color(stop)),
                    )
                }
            }
            if (stops.size < AccentGradient.MAX_STOPS) {
                com.playly.player.designsystem.components.PlaylyIconButton(R.drawable.ic_add, stringResource(R.string.accent_add_stop), onAdd, tint = colors.textSecondary)
            }
            if (stops.size > AccentGradient.MIN_STOPS) {
                com.playly.player.designsystem.components.PlaylyIconButton(R.drawable.ic_remove_circle, stringResource(R.string.accent_remove_stop), onRemove, tint = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun ContrastNote() {
    val colors = PlaylyTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(PlaylyTheme.shapes.small).background(colors.element).padding(PlaylyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
    ) {
        PlaylyIcon(R.drawable.ic_info, contentDescription = null, tint = colors.textMuted, size = 20.dp)
        Text(stringResource(R.string.accent_low_contrast), style = PlaylyTheme.typography.caption, color = colors.textSecondary)
    }
}

/** Defaults of the accent sheet, apart for tests. */
object AccentSheetRules {
    const val DEFAULT_ANGLE = 45f

    /** A second colour that goes with [color]: the hue turned 40°, a little deeper. */
    fun companion(color: Int): Int {
        val hsv = AccentColors.toHsv(color)
        // A grey gets a soft blue so the gradient is visible at all.
        val s = if (hsv[1] < 0.1f) 0.45f else hsv[1]
        return AccentColors.fromHsv(hsv[0] + 40f, s, (hsv[2] * 0.85f).coerceAtLeast(0.45f))
    }
}

private val WIDE = 600.dp
