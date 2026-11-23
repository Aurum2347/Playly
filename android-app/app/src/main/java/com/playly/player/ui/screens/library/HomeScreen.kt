package com.playly.player.ui.screens.library

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.playly.player.R
import com.playly.player.data.artwork.Artwork
import com.playly.player.data.artwork.artwork
import com.playly.player.data.db.TrackListItem
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.LoadingState
import com.playly.player.designsystem.components.MediaCard
import com.playly.player.designsystem.components.PlaylistCover
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylyLogo
import com.playly.player.designsystem.components.PlaylyTopBar
import com.playly.player.designsystem.components.TrackArtwork
import com.playly.player.ui.CollectMessages
import com.playly.player.data.library.browse.CollectionKind
import com.playly.player.ui.actions.LocalTrackActions
import com.playly.player.ui.actions.TrackTarget
import com.playly.player.ui.player.LocalPlayerLauncher
import com.playly.player.ui.player.rememberListOrigin
import java.util.Calendar

/**
 * Home (spec §5): a greeting, quick tiles (favourites, shuffle, recent playlists), then shelves
 * - recently played, new in the library (by when the files came), new albums - and a link to
 * every track. Local data only: no recommendations, no network.
 */
@Composable
fun HomeScreen(
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRecent: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenCollection: (CollectionKind, String) -> Unit,
    onOpenLibrary: () -> Unit,
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
    home: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val shelves by home.shelves.collectAsStateWithLifecycle()
    val nowPlayingId by viewModel.nowPlayingId.collectAsStateWithLifecycle()
    CollectMessages(viewModel.messages)
    Column(Modifier.fillMaxSize()) {
        PlaylyTopBar(
            title = stringResource(greeting()),
            leading = { PlaylyLogo(contentDescription = stringResource(R.string.app_name)) },
            actions = {
                PlaylyIconButton(R.drawable.ic_search, stringResource(R.string.action_search), onOpenSearch)
                PlaylyIconButton(R.drawable.ic_settings, stringResource(R.string.action_settings), onOpenSettings)
            },
        )
        LibraryStateContent(
            state = state,
            onRetry = viewModel::retry,
            onRescan = viewModel::rescan,
            onFolderPicked = { viewModel.addSource(it) },
        ) { _ ->
            val shelf = recent
            val home = shelves
            // Wait for both, so a restored scroll position lands on the same rows.
            if (shelf == null || home == null) {
                LoadingState(stringResource(R.string.state_loading_library))
            } else {
                val launcher = LocalPlayerLauncher.current
                HomeContent(
                    recent = shelf,
                    shelves = home,
                    nowPlayingId = nowPlayingId,
                    actions = HomeActions(
                        onPlay = { list, index, origin ->
                            viewModel.play(list, index)
                            launcher.trackStarted(origin)
                        },
                        onShuffleAll = {
                            tracks?.let { viewModel.playAll(it, shuffle = true) }
                            launcher.trackStarted(null)
                        },
                        onOpenRecent = onOpenRecent,
                        onOpenFavorites = onOpenFavorites,
                        onOpenPlaylist = onOpenPlaylist,
                        onOpenAlbum = { key -> onOpenCollection(CollectionKind.Album, key) },
                        onOpenLibrary = onOpenLibrary,
                    ),
                )
            }
        }
    }
}

private class HomeActions(
    val onPlay: (List<TrackListItem>, Int, Offset?) -> Unit,
    val onShuffleAll: () -> Unit,
    val onOpenRecent: () -> Unit,
    val onOpenFavorites: () -> Unit,
    val onOpenPlaylist: (Long) -> Unit,
    val onOpenAlbum: (String) -> Unit,
    val onOpenLibrary: () -> Unit,
)

@Composable
private fun HomeContent(recent: List<TrackListItem>, shelves: HomeShelves, nowPlayingId: Long?, actions: HomeActions) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = PlaylyTheme.spacing.xxs, bottom = PlaylyTheme.spacing.xl),
    ) {
        item(key = "quick", contentType = "quick") { QuickTiles(shelves, actions) }
        if (recent.isNotEmpty()) {
            item(key = "recent-header", contentType = "shelfHeader") {
                ShelfHeader(stringResource(R.string.home_recent), onSeeAll = actions.onOpenRecent)
            }
            item(key = "recent-shelf", contentType = "shelf") { TrackShelf(recent, nowPlayingId, actions.onPlay) }
        }
        if (shelves.newTracks.isNotEmpty()) {
            item(key = "new-header", contentType = "shelfHeader") {
                ShelfHeader(stringResource(R.string.home_new_tracks), onSeeAll = actions.onOpenLibrary)
            }
            item(key = "new-shelf", contentType = "shelf") { TrackShelf(shelves.newTracks, nowPlayingId, actions.onPlay) }
        }
        if (shelves.newAlbums.isNotEmpty()) {
            item(key = "albums-header", contentType = "shelfHeader") { ShelfHeader(stringResource(R.string.home_new_albums), onSeeAll = null) }
            item(key = "albums-shelf", contentType = "shelf") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = PlaylyTheme.spacing.md - 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xxs),
                ) {
                    items(shelves.newAlbums, key = { it.key }, contentType = { "album" }) { album ->
                        MediaCard(
                            title = album.name.orEmpty(),
                            subtitle = album.artist,
                            artwork = album.cover?.artwork(),
                            placeholderIcon = R.drawable.ic_album,
                            onClick = { actions.onOpenAlbum(album.key) },
                        )
                    }
                }
            }
        }
        item(key = "all", contentType = "all") { AllTracksLink(shelves.trackCount, actions.onOpenLibrary) }
    }
}

/** Spotify-style 2-column tiles: the places a listener goes most, one tap away. */
@Composable
private fun QuickTiles(shelves: HomeShelves, actions: HomeActions) {
    val tiles = buildList<@Composable (Modifier) -> Unit> {
        add { m -> QuickTile(stringResource(R.string.home_shuffle_all), actions.onShuffleAll, m) { IconArt(R.drawable.ic_shuffle) } }
        if (shelves.favorites.count > 0) {
            add { m ->
                QuickTile(stringResource(R.string.favorites_title), actions.onOpenFavorites, m) { IconArt(R.drawable.ic_favorite, liked = true) }
            }
        }
        shelves.playlists.forEach { card ->
            add { m ->
                QuickTile(card.name, { actions.onOpenPlaylist(card.id) }, m) {
                    PlaylistCover(card.covers, card.coverUri, size = TILE_HEIGHT, shape = RectangleShape)
                }
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = PlaylyTheme.spacing.md, vertical = PlaylyTheme.spacing.xs),
        verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
    ) {
        tiles.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs)) {
                pair.forEach { tile -> tile(Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun QuickTile(title: String, onClick: () -> Unit, modifier: Modifier, art: @Composable () -> Unit) {
    val colors = PlaylyTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) PRESSED_SCALE else 1f, PlaylyTheme.motion.press(), label = "tileScale")
    Row(
        modifier
            .height(TILE_HEIGHT)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PlaylyTheme.shapes.small)
            .background(colors.surfaceRaised)
            .border(1.dp, colors.borderFaint, PlaylyTheme.shapes.small)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(TILE_HEIGHT), contentAlignment = Alignment.Center) { art() }
        Text(
            title,
            style = PlaylyTheme.typography.label,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.sm),
        )
    }
}

/** A tile picture drawn from an icon on a soft gradient (no cover to show). */
@Composable
private fun IconArt(@DrawableRes icon: Int, liked: Boolean = false) {
    val colors = PlaylyTheme.colors
    val tint = if (liked) colors.like else colors.accent
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.32f), colors.element))),
        contentAlignment = Alignment.Center,
    ) { PlaylyIcon(icon, contentDescription = null, tint = if (liked) colors.like else colors.textPrimary, size = 24.dp) }
}

/** Section title with an optional "See all" link. */
@Composable
private fun ShelfHeader(title: String, onSeeAll: (() -> Unit)?) {
    val description = stringResource(R.string.action_see_all_description)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = PlaylyTheme.spacing.page, end = PlaylyTheme.spacing.xs, top = PlaylyTheme.spacing.lg)
            .heightIn(min = PlaylyTheme.spacing.minTouch),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = PlaylyTheme.typography.sectionTitle,
            color = PlaylyTheme.colors.textPrimary,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (onSeeAll != null) {
            Box(
                Modifier
                    .heightIn(min = PlaylyTheme.spacing.minTouch)
                    .clip(PlaylyTheme.shapes.pill)
                    .clickable(role = Role.Button, onClick = onSeeAll)
                    .semantics(mergeDescendants = true) { contentDescription = description }
                    .padding(horizontal = PlaylyTheme.spacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.action_see_all), style = PlaylyTheme.typography.label, color = PlaylyTheme.colors.textMuted)
            }
        }
    }
}

/** Horizontal cards; a tap plays the shelf as the queue from that track. */
@Composable
private fun TrackShelf(tracks: List<TrackListItem>, nowPlayingId: Long?, onPlay: (List<TrackListItem>, Int, Offset?) -> Unit) {
    val rowState = rememberLazyListState()
    val origins = rememberListOrigin(rowState, Orientation.Horizontal)
    val unknown = stringResource(R.string.unknown_artist)
    val actions = LocalTrackActions.current
    val menuLabel = stringResource(R.string.player_track_menu)
    LazyRow(
        state = rowState,
        modifier = Modifier.fillMaxWidth().then(origins.modifier),
        contentPadding = PaddingValues(horizontal = PlaylyTheme.spacing.md - 4.dp),
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xxs),
    ) {
        itemsIndexed(tracks, key = { _, track -> track.id }, contentType = { _, _ -> "card" }) { index, track ->
            val art: Artwork = track.artwork()
            MediaCard(
                title = track.title,
                subtitle = track.artist?.takeIf { it.isNotBlank() } ?: unknown,
                artwork = art,
                isActive = track.id == nowPlayingId,
                onClick = { onPlay(tracks, index, origins.of(track.id)) },
                onLongClick = actions?.let { a -> { a.open(TrackTarget(track.id, track.title, track.artist, art)) } },
                longClickLabel = menuLabel,
            )
        }
    }
}

@Composable
private fun AllTracksLink(count: Int, onClick: () -> Unit) {
    val colors = PlaylyTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = PlaylyTheme.spacing.md, vertical = PlaylyTheme.spacing.lg)
            .clip(PlaylyTheme.shapes.card)
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = PlaylyTheme.spacing.md, vertical = PlaylyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(null, size = 40.dp, placeholderIcon = R.drawable.ic_library, shape = PlaylyTheme.shapes.small, iconSize = 20.dp)
        Column(Modifier.weight(1f).padding(horizontal = PlaylyTheme.spacing.sm)) {
            Text(stringResource(R.string.home_all_tracks), style = PlaylyTheme.typography.title, color = colors.textPrimary)
            Text(pluralStringResource(R.plurals.tracks_count, count, count), style = PlaylyTheme.typography.subtitle, color = colors.textMuted)
        }
        PlaylyIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = colors.textMuted, size = 20.dp)
    }
}

private fun greeting(): Int = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> R.string.home_greeting_morning
    in 12..17 -> R.string.home_greeting_day
    in 18..22 -> R.string.home_greeting_evening
    else -> R.string.home_greeting_night
}

private val TILE_HEIGHT = 56.dp
private const val PRESSED_SCALE = 0.97f
