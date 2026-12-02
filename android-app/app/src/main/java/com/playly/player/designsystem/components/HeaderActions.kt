package com.playly.player.designsystem.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.pressScale

/** A header button that shows its label when there is room and only its icon when there is not. */
class HeaderAction(@DrawableRes val icon: Int, val label: String, val onClick: () -> Unit)

/**
 * The row of a page header: [actions] then [end] (the sort). Every part takes the width of its
 * content. When they do not fit, the [actions] drop their labels first; [end] keeps its full
 * label and is only cut down when even the icons leave no room for it.
 */
@Composable
fun RowScope.HeaderActions(actions: List<HeaderAction>, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) {
    val gap = PlaylyTheme.spacing.xxs
    SubcomposeLayout(modifier.weight(1f)) { constraints ->
        val max = constraints.maxWidth
        val gapPx = gap.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val free = loose.copy(maxWidth = Constraints.Infinity)
        val endFull = subcompose("end", end).map { it.measure(free) }
        val endWidth = endFull.sumOf { it.width }
        val wide = subcompose("wide") { actions.forEach { LabeledAction(it) } }.map { it.measure(free) }
        val fits = HeaderActionRules.fits(wide.map { it.width }, endWidth, gapPx, max)
        val chosen = if (fits) wide else subcompose("icons") { actions.forEach { IconAction(it) } }.map { it.measure(loose) }
        val used = chosen.sumOf { it.width } + gapPx * chosen.size
        val endPlaced = if (used + endWidth <= max) {
            endFull
        } else {
            val room = (max - used).coerceAtLeast(0)
            subcompose("endCut", end).map { it.measure(loose.copy(maxWidth = room)) }
        }
        val height = (chosen + endPlaced).maxOfOrNull { it.height } ?: 0
        layout(if (constraints.hasBoundedWidth) max else used + endPlaced.sumOf { it.width }, height) {
            var x = 0
            chosen.forEach {
                it.placeRelative(x, (height - it.height) / 2)
                x += it.width + gapPx
            }
            endPlaced.forEach {
                it.placeRelative(x, (height - it.height) / 2)
                x += it.width
            }
        }
    }
}

/** Width maths of [HeaderActions], apart for tests. */
object HeaderActionRules {
    fun fits(actionWidths: List<Int>, endWidth: Int, gap: Int, max: Int): Boolean =
        actionWidths.sum() + gap * actionWidths.size + endWidth <= max
}

@Composable
private fun LabeledAction(action: HeaderAction) {
    val colors = PlaylyTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .pressScale(interaction, 0.95f)
            .heightIn(min = PlaylyTheme.spacing.minTouch)
            .clip(PlaylyTheme.shapes.pill)
            .clickable(interaction, LocalIndication.current, role = Role.Button, onClick = action.onClick)
            .padding(horizontal = PlaylyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylyIcon(action.icon, contentDescription = null, tint = colors.textSecondary, size = 20.dp, interaction = interaction)
        Spacer(Modifier.width(PlaylyTheme.spacing.xxs))
        Text(action.label, style = PlaylyTheme.typography.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Clip)
    }
}

@Composable
private fun IconAction(action: HeaderAction) {
    PlaylyIconButton(action.icon, action.label, action.onClick, tint = PlaylyTheme.colors.textSecondary)
}
