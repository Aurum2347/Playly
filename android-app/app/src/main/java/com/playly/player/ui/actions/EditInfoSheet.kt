package com.playly.player.ui.actions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.playly.player.R
import com.playly.player.data.db.TrackEntity
import com.playly.player.data.library.TrackInfo
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylySheet
import com.playly.player.designsystem.components.PlaylyTextField

/**
 * "Edit track info" (stage 8 batch C): title, artist, album, year, genre and track number,
 * kept in Playly only; the audio file stays as it is. "Reset" brings back the file's tags.
 */
@Composable
internal fun EditInfoSheet(sheet: TrackSheet.EditInfo, viewModel: TrackActionsViewModel) {
    val track by produceState<TrackEntity?>(null, sheet.trackId) { value = viewModel.track(sheet.trackId) }
    val file by produceState<TrackInfo?>(null, sheet.trackId) { value = viewModel.fileInfo(sheet.trackId) }
    val overrideFlow = remember(sheet.trackId) { viewModel.observeOverride(sheet.trackId) }
    val override by overrideFlow.collectAsState(null)
    PlaylySheet(onDismiss = { if (!sheet.saving) viewModel.dismiss() }) {
        Text(
            stringResource(R.string.info_title),
            style = PlaylyTheme.typography.sectionTitle,
            color = PlaylyTheme.colors.textPrimary,
            modifier = Modifier
                .padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.sm)
                .semantics { heading() },
        )
        val loaded = track
        val fileTags = file
        if (loaded == null || fileTags == null) {
            Spacer(Modifier.height(PlaylyTheme.spacing.xxxl))
        } else {
            InfoFields(loaded, fileTags, hasOverride = override != null, sheet, viewModel)
        }
        Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
    }
}

@Composable
private fun InfoFields(
    track: TrackEntity,
    file: TrackInfo,
    hasOverride: Boolean,
    sheet: TrackSheet.EditInfo,
    viewModel: TrackActionsViewModel,
) {
    val colors = PlaylyTheme.colors
    var title by rememberSaveable(track.id) { mutableStateOf(track.title) }
    var artist by rememberSaveable(track.id) { mutableStateOf(track.artist.orEmpty()) }
    var album by rememberSaveable(track.id) { mutableStateOf(track.album.orEmpty()) }
    var year by rememberSaveable(track.id) { mutableStateOf(track.year?.toString().orEmpty()) }
    var genre by rememberSaveable(track.id) { mutableStateOf(track.genre.orEmpty()) }
    var number by rememberSaveable(track.id) { mutableStateOf(track.trackNumber?.toString().orEmpty()) }
    val edited = TrackInfo(title, artist, album, genre, year.toIntOrNull(), number.toIntOrNull())
    val save = { viewModel.saveInfo(track.id, edited) }
    Column(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PlaylyTheme.spacing.page),
        verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
    ) {
        Text(track.fileName, style = PlaylyTheme.typography.caption, color = colors.textMuted)
        InfoField(R.string.details_field_title, title, file.title, { title = it })
        InfoField(R.string.details_field_artist, artist, file.artist, { artist = it })
        InfoField(R.string.details_field_album, album, file.album, { album = it })
        InfoField(R.string.details_field_year, year, file.year?.toString(), { year = it.digits(4) }, number = true)
        InfoField(R.string.details_field_genre, genre, file.genre, { genre = it })
        InfoField(
            R.string.details_field_track, number, file.trackNumber?.toString(), { number = it.digits(4) },
            number = true, ime = ImeAction.Done, onDone = save,
        )
        Text(stringResource(R.string.info_hint), style = PlaylyTheme.typography.caption, color = colors.textMuted)
        if (!edited.isValid) {
            Text(stringResource(R.string.tags_title_required), style = PlaylyTheme.typography.subtitle, color = colors.danger)
        }
        Spacer(Modifier.height(PlaylyTheme.spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm)) {
            PlaylyButton(
                stringResource(R.string.action_save),
                onClick = save,
                enabled = edited.isValid && !sheet.saving,
                modifier = Modifier.weight(1f),
            )
            PlaylyButton(
                stringResource(R.string.action_cancel),
                onClick = viewModel::dismiss,
                style = PlaylyButtonStyle.Secondary,
                enabled = !sheet.saving,
                modifier = Modifier.weight(1f),
            )
        }
        if (hasOverride) {
            PlaylyButton(
                stringResource(R.string.info_reset),
                onClick = { viewModel.resetInfo(track.id) },
                style = PlaylyButtonStyle.Secondary,
                enabled = !sheet.saving,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun String.digits(max: Int) = filter(Char::isDigit).take(max)

/** A captioned field; when the value differs from the file, the caption says what the file has. */
@Composable
private fun InfoField(
    label: Int,
    value: String,
    fileValue: String?,
    onChange: (String) -> Unit,
    number: Boolean = false,
    ime: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xxs)) {
        val text = stringResource(label)
        val changed = value.trim() != fileValue.orEmpty()
        val caption = if (changed) {
            stringResource(R.string.info_in_file, text, fileValue?.takeIf { it.isNotBlank() } ?: stringResource(R.string.info_in_file_empty))
        } else {
            text
        }
        Text(
            caption,
            style = PlaylyTheme.typography.caption,
            color = if (changed) PlaylyTheme.colors.accent else PlaylyTheme.colors.textMuted,
        )
        PlaylyTextField(
            value = value,
            onValueChange = { onChange(it.take(TrackInfo.MAX_LENGTH)) },
            label = text,
            imeAction = ime,
            onImeAction = onDone,
            keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
        )
    }
}
