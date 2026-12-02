package com.playly.player.ui.actions

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylySheet
import com.playly.player.designsystem.components.SheetAction

/** One bulk action of the selection bar. */
internal class BulkAction(@param:DrawableRes val icon: Int, val label: String, val pinned: Boolean = false, val onClick: () -> Unit)

/**
 * The bulk actions of the selection bar. A wide window (landscape, tablet) shows them all as
 * icons; a phone in portrait keeps the pinned ones as icons and puts the rest behind "⋮", so
 * the count in the title still has room.
 */
@Composable
internal fun SelectionBulkActions(enabled: Boolean, actions: List<BulkAction>) {
    val wide = LocalConfiguration.current.screenWidthDp >= WIDE_DP
    val inline = if (wide) actions else actions.filter { it.pinned }
    val more = actions - inline.toSet()
    inline.forEach { PlaylyIconButton(it.icon, it.label, it.onClick, enabled = enabled) }
    if (wide || more.isEmpty()) return
    var open by rememberSaveable { mutableStateOf(false) }
    PlaylyIconButton(R.drawable.ic_more_vert, stringResource(R.string.selection_more), { open = true }, enabled = enabled)
    if (open && enabled) {
        PlaylySheet(onDismiss = { open = false }) { close ->
            more.forEach { action -> SheetAction(action.icon, action.label, onClick = { close(action.onClick) }) }
            Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
        }
    }
}

/** Width from which every bulk action fits next to the title. */
private const val WIDE_DP = 480
