package com.playly.player.ui.screens.backdrop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.settings.AccentGradient
import com.playly.player.data.settings.BackdropKind
import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.data.settings.ParticleKind
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.accentPaint
import com.playly.player.designsystem.components.AngleDial
import com.playly.player.designsystem.components.ArtworkPlaceholder
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyChip
import com.playly.player.designsystem.components.PlaylyColorPicker
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylySeekBar
import com.playly.player.ui.backdrop.BackdropBlurSupported
import com.playly.player.ui.screens.settings.AccentPresets
import com.playly.player.ui.screens.settings.AccentSheetRules
import com.playly.player.ui.screens.settings.StopsRow
import kotlin.math.roundToInt

/** The editor's controls: the kind, what that kind needs, then the effects. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BackdropControls(
    draft: BackdropDraft,
    hasPicture: Boolean,
    onEdit: ((BackdropStyle) -> BackdropStyle) -> Unit,
    onKind: (BackdropKind) -> Unit,
    onPickImage: () -> Unit,
    onRemoveImage: () -> Unit,
    particleActions: ParticleActions,
) {
    val style = draft.style
    val spacing = PlaylyTheme.spacing
    Caption(stringResource(R.string.backdrop_kind_label))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        BackdropKind.entries.forEach { kind ->
            PlaylyChip(stringResource(kind.chipLabel), selected = style.kind == kind, onClick = { onKind(kind) })
        }
    }
    when (style.kind) {
        BackdropKind.None -> Unit
        BackdropKind.Image -> ImageControls(style, draft.file != null, hasPicture, onEdit, onPickImage, onRemoveImage)
        BackdropKind.Cover -> Note(stringResource(R.string.backdrop_cover_note))
        BackdropKind.Gradient -> GradientControls(style, onEdit)
        BackdropKind.Solid -> {
            Caption(stringResource(R.string.backdrop_color))
            PlaylyColorPicker(color = style.solidColor, onColor = { c -> onEdit { it.copy(solidColor = c) } }, presets = AccentPresets)
        }
    }
    if (style.kind != BackdropKind.None) EffectControls(style, onEdit)
    ParticleControls(style, particleActions, onEdit)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParticleControls(style: BackdropStyle, actions: ParticleActions, onEdit: ((BackdropStyle) -> BackdropStyle) -> Unit) {
    val spacing = PlaylyTheme.spacing
    SectionLabel(stringResource(R.string.particles_title))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        ParticleKind.entries.forEach { kind ->
            PlaylyChip(stringResource(kind.chipLabel), selected = style.particles == kind, onClick = { onEdit { it.copy(particles = kind) } })
        }
    }
    if (style.particles == ParticleKind.None) return
    if (style.particles == ParticleKind.Custom) OwnParticleControls(style, actions, onEdit)
    ValueSlider(stringResource(R.string.particles_density), style.particleDensity, 0f, 1f, percent(style.particleDensity)) { v ->
        onEdit { it.copy(particleDensity = v) }
    }
    ValueSlider(stringResource(R.string.particles_speed), style.particleSpeed, 0f, 1f, percent(style.particleSpeed)) { v ->
        onEdit { it.copy(particleSpeed = v) }
    }
    ValueSlider(stringResource(R.string.particles_size), style.particleSize, 0f, 1f, percent(style.particleSize)) { v ->
        onEdit { it.copy(particleSize = v) }
    }
    ValueSlider(stringResource(R.string.particles_blur), style.particleBlur, 0f, 1f, percent(style.particleBlur)) { v ->
        onEdit { it.copy(particleBlur = v) }
    }
    ValueSlider(stringResource(R.string.particles_dim), style.particleDim, 0f, 1f, percent(style.particleDim)) { v ->
        onEdit { it.copy(particleDim = v) }
    }
    Note(stringResource(R.string.particles_note))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImageControls(
    style: BackdropStyle,
    hasFile: Boolean,
    hasPicture: Boolean,
    onEdit: ((BackdropStyle) -> BackdropStyle) -> Unit,
    onPickImage: () -> Unit,
    onRemoveImage: () -> Unit,
) {
    val spacing = PlaylyTheme.spacing
    if (!hasFile) Note(stringResource(R.string.backdrop_no_image))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        PlaylyButton(
            text = stringResource(if (hasFile) R.string.backdrop_change_image else R.string.backdrop_pick_image),
            onClick = onPickImage,
            style = PlaylyButtonStyle.Secondary,
            icon = R.drawable.ic_image,
        )
        if (hasFile) PlaylyButton(text = stringResource(R.string.backdrop_remove_image), onClick = onRemoveImage, style = PlaylyButtonStyle.Text)
    }
    if (!hasPicture) return
    SectionLabel(stringResource(R.string.backdrop_position))
    // The same as dragging and pinching the preview, for TalkBack and precise moves.
    ValueSlider(stringResource(R.string.backdrop_pos_x), style.offsetX, -1f, 1f, percent(style.offsetX)) { v -> onEdit { it.copy(offsetX = v) } }
    ValueSlider(stringResource(R.string.backdrop_pos_y), style.offsetY, -1f, 1f, percent(style.offsetY)) { v -> onEdit { it.copy(offsetY = v) } }
    ValueSlider(
        stringResource(R.string.backdrop_scale), style.scale, 1f, BackdropRules.MAX_SCALE,
        stringResource(R.string.backdrop_scale_value, ((style.scale * 100).roundToInt() / 100f).toString()),
    ) { v -> onEdit { it.copy(scale = v) } }
    PlaylyButton(
        text = stringResource(R.string.backdrop_center),
        onClick = { onEdit { it.copy(offsetX = 0f, offsetY = 0f, scale = 1f) } },
        style = PlaylyButtonStyle.Text,
        enabled = style.offsetX != 0f || style.offsetY != 0f || style.scale != 1f,
    )
}

@Composable
private fun GradientControls(style: BackdropStyle, onEdit: ((BackdropStyle) -> BackdropStyle) -> Unit) {
    val gradient = style.gradientValue
    val stops = gradient.colors
    var editing by rememberSaveable { mutableIntStateOf(0) }
    val index = editing.coerceIn(stops.indices)
    fun set(g: AccentGradient) = onEdit { it.copy(gradient = g.encode()) }
    Caption(stringResource(R.string.backdrop_colors))
    StopsRow(
        stops = stops,
        editing = index,
        onEdit = { editing = it },
        onAdd = {
            set(gradient.copy(colors = stops + AccentSheetRules.companion(stops.last())))
            editing = stops.size
        },
        onRemove = {
            set(gradient.copy(colors = stops.filterIndexed { i, _ -> i != index }))
            editing = index.coerceAtMost(stops.size - 2)
        },
    )
    PlaylyColorPicker(
        color = stops[index],
        onColor = { c -> set(gradient.copy(colors = stops.mapIndexed { i, old -> if (i == index) c else old })) },
        presets = AccentPresets,
    )
    Caption(stringResource(R.string.accent_angle))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AngleDial(angle = gradient.angle, onAngle = { a -> set(gradient.copy(angle = a)) }, preview = stops.map { Color(it) })
    }
}

@Composable
private fun EffectControls(style: BackdropStyle, onEdit: ((BackdropStyle) -> BackdropStyle) -> Unit) {
    SectionLabel(stringResource(R.string.backdrop_effects))
    ValueSlider(stringResource(R.string.backdrop_dim), style.dim, 0f, BackdropRules.MAX_DIM, percent(style.dim)) { v -> onEdit { it.copy(dim = v) } }
    // RenderEffect blur exists from Android 12; on older phones the slider is not offered.
    if (BackdropBlurSupported && (style.kind == BackdropKind.Image || style.kind == BackdropKind.Cover)) {
        ValueSlider(stringResource(R.string.backdrop_blur), style.blur, 0f, 1f, percent(style.blur)) { v -> onEdit { it.copy(blur = v) } }
    }
    ValueSlider(
        stringResource(R.string.backdrop_brightness), style.brightness, BackdropRules.MIN_BRIGHTNESS, BackdropRules.MAX_BRIGHTNESS, percent(style.brightness),
    ) { v -> onEdit { it.copy(brightness = v) } }
    ValueSlider(stringResource(R.string.backdrop_saturation), style.saturation, 0f, BackdropRules.MAX_SATURATION, percent(style.saturation)) { v ->
        onEdit { it.copy(saturation = v) }
    }
    ValueSlider(stringResource(R.string.backdrop_ui_opacity), style.uiOpacity, BackdropRules.MIN_UI_OPACITY, 1f, percent(style.uiOpacity)) { v ->
        onEdit { it.copy(uiOpacity = v) }
    }
    ValueSlider(stringResource(R.string.backdrop_vignette), style.vignette, 0f, 1f, percent(style.vignette)) { v -> onEdit { it.copy(vignette = v) } }
    if (style.vignette > 0f) {
        ValueSlider(stringResource(R.string.backdrop_vignette_size), style.vignetteSize, 0f, 1f, percent(style.vignetteSize)) { v ->
            onEdit { it.copy(vignetteSize = v) }
        }
        ValueSlider(stringResource(R.string.backdrop_vignette_softness), style.vignetteSoftness, 0f, 1f, percent(style.vignetteSoftness)) { v ->
            onEdit { it.copy(vignetteSoftness = v) }
        }
    }
}

/** A labelled slider over [min]..[max]; the value moves live while dragging. */
@Composable
internal fun ValueSlider(label: String, value: Float, min: Float, max: Float, valueText: String, onValue: (Float) -> Unit) {
    val colors = PlaylyTheme.colors
    val span = max - min
    val fraction = if (span > 0f) ((value - min) / span).coerceIn(0f, 1f) else 0f
    val set = { f: Float -> onValue(min + f.coerceIn(0f, 1f) * span) }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = PlaylyTheme.typography.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
            Text(valueText, style = PlaylyTheme.typography.subtitle, color = colors.textMuted)
        }
        PlaylySeekBar(fraction = fraction, onScrub = set, onSeek = set, contentDescription = label, stateDescription = valueText)
    }
}

@Composable
internal fun percent(value: Float): String = stringResource(R.string.backdrop_percent, (value * 100).roundToInt())

@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(text, style = PlaylyTheme.typography.caption, color = PlaylyTheme.colors.textMuted, modifier = modifier)
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text,
        style = PlaylyTheme.typography.title,
        color = PlaylyTheme.colors.textPrimary,
        modifier = Modifier.padding(top = PlaylyTheme.spacing.xs).semantics { heading() },
    )
}

@Composable
internal fun Note(text: String) {
    Text(text, style = PlaylyTheme.typography.subtitle, color = PlaylyTheme.colors.textSecondary)
}

private val BackdropKind.chipLabel: Int
    get() = when (this) {
        BackdropKind.None -> R.string.backdrop_kind_none
        BackdropKind.Image -> R.string.backdrop_kind_image
        BackdropKind.Cover -> R.string.backdrop_kind_cover
        BackdropKind.Gradient -> R.string.backdrop_kind_gradient
        BackdropKind.Solid -> R.string.backdrop_kind_solid
    }

/** One fake track row of the preview. */
@Composable
internal fun MockRow(modifier: Modifier = Modifier) {
    val colors = PlaylyTheme.colors
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics { },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
    ) {
        ArtworkPlaceholder(size = 44.dp)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.accent_preview_title), style = PlaylyTheme.typography.title, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.accent_preview_artist), style = PlaylyTheme.typography.subtitle, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The fake mini-player at the bottom of the preview, on the bar colour. */
@Composable
internal fun MockMiniPlayer(modifier: Modifier = Modifier) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    Column(modifier.fillMaxWidth().clip(PlaylyTheme.shapes.large).background(colors.elevated).clearAndSetSemantics { }) {
        Row(
            Modifier.padding(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            ArtworkPlaceholder(size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.accent_preview_title), style = PlaylyTheme.typography.title, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.accent_preview_artist), style = PlaylyTheme.typography.subtitle, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(40.dp).clip(CircleShape).background(colors.accentPaint), contentAlignment = Alignment.Center) {
                PlaylyIcon(R.drawable.ic_play, contentDescription = null, tint = colors.onAccent, size = 18.dp)
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = spacing.xs).height(2.dp).background(colors.track))
    }
}
