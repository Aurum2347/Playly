package com.playly.player.ui.actions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.playly.player.PlaylyApplication
import com.playly.player.R
import com.playly.player.core.SearchText
import com.playly.player.data.artwork.Artwork
import com.playly.player.data.artwork.artwork
import com.playly.player.data.library.browse.LibraryIndex
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylySheet
import com.playly.player.designsystem.components.PlaylyTextField
import com.playly.player.designsystem.components.TrackArtwork

/**
 * "Cover from tracks": a grid of the library's album covers with a filter. A tap hands the
 * album's cover to [onPick] and closes the sheet. Used for playlists and single tracks.
 */
@Composable
internal fun CoverPickerSheet(onPick: (Artwork) -> Unit, onDismiss: () -> Unit) {
    val browser = (LocalContext.current.applicationContext as PlaylyApplication).container.browser
    val index by browser.index.collectAsStateWithLifecycle(initialValue = null)
    var query by rememberSaveable { mutableStateOf("") }
    val choices = remember(index, query) { index?.let { coverChoices(it, query) } }
    PlaylySheet(onDismiss = onDismiss) { close ->
        Column(Modifier.fillMaxWidth().fillMaxHeight(SHEET_HEIGHT)) {
            Text(
                stringResource(R.string.cover_picker_title),
                style = PlaylyTheme.typography.sectionTitle,
                color = PlaylyTheme.colors.textPrimary,
                modifier = Modifier
                    .padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xs)
                    .semantics { heading() },
            )
            PlaylyTextField(
                value = query,
                onValueChange = { query = it },
                label = stringResource(R.string.cover_picker_search),
                leadingIcon = R.drawable.ic_search,
                onClear = { query = "" },
                modifier = Modifier.fillMaxWidth().padding(horizontal = PlaylyTheme.spacing.page),
            )
            Spacer(Modifier.height(PlaylyTheme.spacing.sm))
            when {
                choices == null -> Unit
                choices.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.cover_picker_empty), style = PlaylyTheme.typography.subtitle, color = PlaylyTheme.colors.textMuted)
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(CELL),
                    contentPadding = PaddingValues(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.md),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(choices, key = { it.key }, contentType = { "cover" }) { choice ->
                        CoverChoiceCell(choice) { close { onPick(choice.artwork) } }
                    }
                }
            }
        }
    }
}

private class CoverChoice(val key: String, val title: String, val artwork: Artwork)

private fun coverChoices(index: LibraryIndex, query: String): List<CoverChoice> {
    val needle = SearchText.normalize(query.trim())
    return index.albums.mapNotNull { album ->
        val cover = album.cover ?: return@mapNotNull null
        val name = album.name ?: cover.title
        if (needle.isNotEmpty() && needle !in SearchText.normalize(name) && needle !in SearchText.normalize(album.artist.orEmpty())) {
            return@mapNotNull null
        }
        CoverChoice(album.key, name, cover.artwork())
    }
}

@Composable
private fun CoverChoiceCell(choice: CoverChoice, onClick: () -> Unit) {
    Column(
        Modifier
            .clickable(onClickLabel = stringResource(R.string.cover_picker_use), onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            TrackArtwork(choice.artwork, size = CELL, shape = PlaylyTheme.shapes.small, iconSize = 28.dp, modifier = Modifier.fillMaxSize())
        }
        Text(
            choice.title,
            style = PlaylyTheme.typography.caption,
            color = PlaylyTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = PlaylyTheme.spacing.xxs),
        )
    }
}

private val CELL = 104.dp
private const val SHEET_HEIGHT = 0.9f
