package com.playly.player.ui.screens.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.core.AppIcon
import com.playly.player.core.AppIcons
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylySheet
import com.playly.player.designsystem.gridItemMotion

/** The squircle the previews are cut to (the drafts' corner: 125 of 590). */
private val IconShape = RoundedCornerShape(percent = 21)

/**
 * 2.2 S3: an adaptive icon as a launcher draws it: both 108dp layers, scaled so their visible
 * 72dp middle fills [size], under a rounded mask.
 */
@Composable
fun AppIconPreview(icon: AppIcon, size: Dp, modifier: Modifier = Modifier) {
    val layer = size * (108f / 72f)
    Box(modifier.size(size).clip(IconShape), contentAlignment = Alignment.Center) {
        Image(painterResource(icon.background), contentDescription = null, modifier = Modifier.requiredSize(layer))
        Image(painterResource(icon.foreground), contentDescription = null, modifier = Modifier.requiredSize(layer))
    }
}

/** Settings > Appearance > App icon: every icon with its name; a tap switches at once. */
@Composable
internal fun AppIconSheet(current: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val spacing = PlaylyTheme.spacing
    val cell = 76.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    PlaylySheet(onDismiss) { close ->
        Text(
            stringResource(R.string.app_icon_title),
            style = PlaylyTheme.typography.sectionTitle,
            color = PlaylyTheme.colors.textPrimary,
            modifier = Modifier.padding(horizontal = spacing.page, vertical = spacing.xs),
        )
        Text(
            stringResource(R.string.app_icon_hint),
            style = PlaylyTheme.typography.caption,
            color = PlaylyTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = spacing.page).padding(bottom = spacing.sm),
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(cell),
            modifier = Modifier.heightIn(max = 460.dp).padding(horizontal = spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            items(AppIcons.all, key = { it.id }) { icon ->
                AppIconTile(icon, icon.id == current, gridItemMotion()) {
                    if (icon.id == current) close {} else close { onSelect(icon.id) }
                }
            }
        }
    }
}

@Composable
private fun AppIconTile(icon: AppIcon, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = PlaylyTheme.colors
    val mark by animateFloatAsState(if (active) 1f else 0f, PlaylyTheme.motion.standard(), label = "appIconActive")
    val name = stringResource(icon.name)
    val selectedLabel = stringResource(R.string.app_icon_selected)
    Column(
        modifier
            .clip(PlaylyTheme.shapes.medium)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = name
                role = Role.RadioButton
                selected = active
                if (active) stateDescription = selectedLabel
                onClick { onClick(); true }
            }
            .padding(vertical = PlaylyTheme.spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .border(2.dp, colors.accent.copy(alpha = mark), RoundedCornerShape(percent = 24))
                .padding(4.dp),
        ) {
            AppIconPreview(icon, 64.dp)
        }
        Text(
            name,
            style = PlaylyTheme.typography.caption,
            color = if (active) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = PlaylyTheme.spacing.xxs, start = 4.dp, end = 4.dp),
        )
    }
}
