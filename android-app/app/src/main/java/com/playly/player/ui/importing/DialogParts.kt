package com.playly.player.ui.importing

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.accentPaint
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.popIn

/*
 * Pieces of the "Add tracks" windows, shared with the ".playly" pack windows so that every
 * long file job (import, export) looks the same.
 */

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DialogButtons(content: @Composable () -> Unit) {
    // Wraps under a large font or in a narrow window instead of squeezing the labels.
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
    ) { content() }
}

@Composable
internal fun DialogTitle(text: String) {
    Text(
        text,
        style = PlaylyTheme.typography.sectionTitle,
        color = PlaylyTheme.colors.textPrimary,
        modifier = Modifier.semantics { heading() },
    )
}

/** The body between title and buttons scrolls when the window is short (landscape, large font). */
@Composable
internal fun ColumnScope.ScrollingBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
        content = content,
    )
}

/** A thin pill filled to [fraction] (0..1); TalkBack reads it as a progress bar named [label]. */
@Composable
internal fun PlaylyProgressBar(fraction: Float, label: String) {
    val colors = PlaylyTheme.colors
    val target = fraction.coerceIn(0f, 1f)
    val shown by animateFloatAsState(target, PlaylyTheme.motion.standard(), label = "jobProgress")
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(PlaylyTheme.shapes.pill)
            .background(colors.track)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f)
            },
    ) {
        Box(Modifier.fillMaxWidth(shown).height(6.dp).clip(PlaylyTheme.shapes.pill).background(colors.accentPaint))
    }
}

/** Round check (accent) or error badge next to the result title; [muted] greys a check. */
@Composable
internal fun ResultHeader(ok: Boolean, muted: Boolean, playOn: Any, title: String) {
    val colors = PlaylyTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm)) {
        Box(
            Modifier
                .popIn(PlaylyTheme.motion)
                .size(40.dp)
                .clip(CircleShape)
                .then(if (ok && !muted) Modifier.background(colors.accentPaint) else Modifier.background(colors.elementStrong)),
            contentAlignment = Alignment.Center,
        ) {
            PlaylyIcon(
                if (ok) R.drawable.ic_check else R.drawable.ic_error,
                contentDescription = null,
                tint = when {
                    ok && !muted -> colors.onAccent
                    ok -> colors.textPrimary
                    else -> colors.danger
                },
                size = 22.dp,
                playOn = playOn,
            )
        }
        DialogTitle(title)
    }
}

@Composable
internal fun ProblemList(title: String, lines: List<String>) {
    val colors = PlaylyTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PlaylyTheme.shapes.medium)
            .background(colors.element)
            .border(PlaylyTheme.spacing.hairline, colors.borderSoft, PlaylyTheme.shapes.medium)
            .padding(PlaylyTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title.uppercase(), style = PlaylyTheme.typography.overline, color = colors.textMuted, modifier = Modifier.semantics { heading() })
        lines.forEach { Text(it, style = PlaylyTheme.typography.subtitle, color = colors.textSecondary) }
    }
}
