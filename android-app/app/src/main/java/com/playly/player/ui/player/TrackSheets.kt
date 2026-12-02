package com.playly.player.ui.player

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.core.net.toUri
import com.playly.player.R
import com.playly.player.data.library.TrackFacts
import com.playly.player.data.db.TrackEntity
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylySheet

private sealed interface Details {
    data object Loading : Details
    data object Gone : Details
    data class Loaded(val track: TrackEntity) : Details
}

/** The track details sheet: a card with the cover, the file facts, listening numbers and the path (2.1 stage 5). */
@Composable
internal fun TrackDetailsSheet(
    trackId: Long,
    load: suspend (Long) -> TrackEntity?,
    facts: suspend (TrackEntity) -> TrackFacts?,
    onDismiss: () -> Unit,
) {
    val details by produceState<Details>(Details.Loading, trackId) {
        value = load(trackId)?.let { Details.Loaded(it) } ?: Details.Gone
    }
    PlaylySheet(onDismiss = onDismiss) {
        Text(
            stringResource(R.string.track_menu_details),
            style = PlaylyTheme.typography.sectionTitle,
            color = PlaylyTheme.colors.textPrimary,
            modifier = Modifier
                .padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.sm)
                .semantics { heading() },
        )
        when (val current = details) {
            Details.Loading -> Spacer(Modifier.height(PlaylyTheme.spacing.xxxl))
            Details.Gone -> DetailsNote(stringResource(R.string.details_not_found))
            is Details.Loaded -> TrackDetailsCard(current.track, facts)
        }
        Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
    }
}

@Composable
private fun DetailsNote(text: String) {
    Text(
        text,
        style = PlaylyTheme.typography.subtitle,
        color = PlaylyTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xs),
    )
}

/**
 * Hands the file to another app through the system share sheet, with a one-off read grant for
 * the receiver. False when the file is gone or nothing can receive it.
 */
internal fun shareTrack(context: Context, track: TrackEntity?): Boolean {
    if (track == null || !track.isAvailable) return false
    val uri = track.uri.toUri()
    val send = Intent(Intent.ACTION_SEND)
        .setType(track.mimeType ?: "audio/*")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // ClipData carries the grant into the chooser's preview as well.
    send.clipData = ClipData.newRawUri(track.title, uri)
    return try {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share_chooser_title)))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
