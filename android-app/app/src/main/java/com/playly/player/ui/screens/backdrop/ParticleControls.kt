package com.playly.player.ui.screens.backdrop

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.data.settings.ParticleImageStore
import com.playly.player.data.settings.ParticleKind
import com.playly.player.data.settings.ParticleRules
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylySwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the own particle pictures need from the editor (2.2). */
class ParticleActions(val onPick: () -> Unit, val onRemove: (String) -> Unit, val onClear: () -> Unit)

/** Own pictures: thumbnails (long-press or the cross removes one), add, clear, colour toggle. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OwnParticleControls(style: BackdropStyle, actions: ParticleActions, onEdit: ((BackdropStyle) -> BackdropStyle) -> Unit) {
    val spacing = PlaylyTheme.spacing
    val names = style.particleImages
    Caption(stringResource(R.string.particles_own_title))
    if (names.isEmpty()) Note(stringResource(R.string.particles_own_empty, ParticleRules.MAX_IMAGES))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        names.forEachIndexed { i, name -> ParticleThumb(name, i + 1) { actions.onRemove(name) } }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        PlaylyButton(
            text = stringResource(R.string.particles_own_add),
            onClick = actions.onPick,
            style = PlaylyButtonStyle.Secondary,
            icon = R.drawable.ic_image,
            enabled = ParticleRules.roomFor(names) > 0,
        )
        if (names.isNotEmpty()) PlaylyButton(text = stringResource(R.string.particles_own_clear), onClick = actions.onClear, style = PlaylyButtonStyle.Text)
    }
    val tintLabel = stringResource(R.string.particles_own_tint)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = spacing.minTouch)
            .toggleable(value = style.particleTint, role = Role.Switch, onValueChange = { v -> onEdit { it.copy(particleTint = v) } }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Caption(tintLabel, Modifier.weight(1f))
        PlaylySwitch(checked = style.particleTint)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ParticleThumb(name: String, number: Int, onRemove: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val bitmap by produceState<ImageBitmap?>(null, name) {
        value = withContext(Dispatchers.IO) { ParticleImageStore.load(context, name)?.asImageBitmap() }
    }
    val colors = PlaylyTheme.colors
    val label = stringResource(R.string.particles_own_item, number)
    val removeLabel = stringResource(R.string.particles_own_remove)
    Box(
        Modifier
            .size(THUMB)
            .clip(PlaylyTheme.shapes.small)
            .background(colors.surfaceRaised)
            .combinedClickable(onClickLabel = null, onLongClickLabel = removeLabel, onClick = {}, onLongClick = onRemove)
            .semantics {
                contentDescription = label
                customActions = listOf(CustomAccessibilityAction(removeLabel) { onRemove(); true })
            },
    ) {
        bitmap?.let { Image(it, null, Modifier.size(THUMB).padding(6.dp), contentScale = ContentScale.Fit) }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(24.dp)
                .clip(CircleShape)
                .clickable(onClick = onRemove)
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(colors.elevated), contentAlignment = Alignment.Center) {
                PlaylyIcon(R.drawable.ic_close, null, size = 14.dp)
            }
        }
    }
}

private val THUMB = 56.dp

internal val ParticleKind.chipLabel: Int
    get() = when (this) {
        ParticleKind.None -> R.string.particles_none
        ParticleKind.Dots -> R.string.particles_dots
        ParticleKind.Bubbles -> R.string.particles_bubbles
        ParticleKind.Snow -> R.string.particles_snow
        ParticleKind.Stars -> R.string.particles_stars
        ParticleKind.Custom -> R.string.particles_custom
    }
