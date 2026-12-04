package com.playly.player.ui.screens.library

import com.playly.player.designsystem.entrance
import com.playly.player.designsystem.components.LikedCover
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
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
import com.playly.player.data.playlists.PlaylistCard
import com.playly.player.designsystem.components.PlaylistCover
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.LoadingState
import com.playly.player.designsystem.components.MediaCard
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylyLogo
import com.playly.player.designsystem.components.PlaylyTopBar
import com.playly.player.designsystem.components.TrackArtwork
import com.playly.player.ui.CollectMessages
import com.playly.player.ui.actions.LocalTrackActions
import com.playly.player.ui.actions.TrackTarget
import com.playly.player.ui.player.LocalPlayerLauncher
import com.playly.player.ui.player.rememberListOrigin
import java.util.Calendar

/**
 * Home (spec §5): a greeting, two quick tiles (favourites and the queue), the "Recently played"
 * shelf (a hint until something was played), the user's playlists and a link to every track.
 * Search is its own tab, so the top bar only has Settings. Local data only: no
 * recommendations, no network.
 */
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenRecent: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenLibrary: () -> Unit,
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
    home: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val shelves by home.shelves.collectAsStateWithLifecycle()
    val nowPlayingId by viewModel.nowPlayingId.collectAsStateWithLifecycle()
    CollectMessages(viewModel.messages)
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.canScrollBackward } }
    Column(Modifier.fillMaxSize()) {
        PlaylyTopBar(
            title = stringResource(greeting()),
            leading = { PlaylyLogo(contentDescription = stringResource(R.string.app_name)) },
            actions = {
                // 2.3 S3: the dice, a random track ("Feeling lucky!"); a paused player stays paused.
                DiceButton(hasTracks = (shelves?.trackCount ?: 0) > 0, onRoll = viewModel::feelingLucky)
                PlaylyIconButton(R.drawable.ic_settings, stringResource(R.string.action_settings), onOpenSettings)
            },
            scrolled = scrolled,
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
                    listState = listState,
                    recent = shelf,
                    shelves = home,
                    nowPlayingId = nowPlayingId,
                    actions = HomeActions(
                        onPlay = { list, index, origin ->
                            viewModel.play(list, index)
                            launcher.trackStarted(origin)
                        },
                        onOpenQueue = { launcher.openQueue() },
                        onOpenRecent = onOpenRecent,
                        onOpenFavorites = onOpenFavorites,
                        onOpenLibrary = onOpenLibrary,
                        onOpenPlaylist = onOpenPlaylist,
                        onOpenPlaylists = onOpenPlaylists,
                    ),
                )
            }
        }
    }
}

/** The title over Home: a greeting for the time of day. */
private fun greeting(): Int = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> R.string.home_greeting_morning
    in 12..17 -> R.string.home_greeting_day
    in 18..22 -> R.string.home_greeting_evening
    else -> R.string.home_greeting_night
}

private class HomeActions(
    val onPlay: (List<TrackListItem>, Int, Offset?) -> Unit,
    val onOpenQueue: () -> Unit,
    val onOpenRecent: () -> Unit,
    val onOpenFavorites: () -> Unit,
    val onOpenLibrary: () -> Unit,
    val onOpenPlaylist: (Long) -> Unit,
    val onOpenPlaylists: () -> Unit,
)

@Composable
private fun HomeContent(
    listState: LazyListState,
    recent: List<TrackListItem>,
    shelves: HomeShelves,
    nowPlayingId: Long?,
    actions: HomeActions,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = PlaylyTheme.spacing.xxs, bottom = PlaylyTheme.spacing.xl),
    ) {
        item(key = "quick", contentType = "quick") { QuickTiles(hasQueue = nowPlayingId != null, actions) }
        item(key = "recent-header", contentType = "shelfHeader") {
            ShelfHeader(stringResource(R.string.home_recent), onSeeAll = actions.onOpenRecent.takeIf { recent.isNotEmpty() })
        }
        if (recent.isNotEmpty()) {
            item(key = "recent-shelf", contentType = "shelf") { TrackShelf(recent, nowPlayingId, actions.onPlay) }
        } else {
            // First launch: say what will appear here instead of leaving a gap.
            item(key = "recent-hint", contentType = "hint") { ShelfHint(stringResource(R.string.home_recent_empty)) }
        }
        if (shelves.playlists.isNotEmpty()) {
            item(key = "playlists-header", contentType = "shelfHeader") {
                ShelfHeader(stringResource(R.string.nav_playlists), onSeeAll = actions.onOpenPlaylists)
            }
            item(key = "playlists-shelf", contentType = "shelf") { PlaylistShelf(shelves.playlists, actions.onOpenPlaylist) }
        }
        item(key = "all", contentType = "all") { AllTracksLink(shelves.trackCount, actions.onOpenLibrary) }
    }
}

/** Two tiles side by side: favourites, and the queue (opens the player on its queue sheet). */
@Composable
private fun QuickTiles(hasQueue: Boolean, actions: HomeActions) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
    ) {
        QuickTile(stringResource(R.string.favorites_title), actions.onOpenFavorites, Modifier.weight(1f)) {
            LikedCover(Modifier.fillMaxSize(), shape = RectangleShape)
        }
        QuickTile(stringResource(R.string.queue_title), actions.onOpenQueue, Modifier.weight(1f), enabled = hasQueue) {
            IconArt(R.drawable.ic_queue_music)
        }
    }
}

@Composable
private fun QuickTile(title: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean = true, art: @Composable () -> Unit) {
    val colors = PlaylyTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) PRESSED_SCALE else 1f, PlaylyTheme.motion.press(), label = "tileScale")
    // Nothing playing: the queue tile stays in place (the row keeps its shape) but dims.
    val dim by animateFloatAsState(if (enabled) 1f else DISABLED_ALPHA, PlaylyTheme.motion.fade(), label = "tileDim")
    Row(
        modifier
            .entrance()
            .height(TILE_HEIGHT)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = dim
            }
            .clip(PlaylyTheme.shapes.small)
            .background(colors.surfaceRaised)
            .border(PlaylyTheme.spacing.hairline, colors.borderFaint, PlaylyTheme.shapes.small)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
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
private fun IconArt(@DrawableRes icon: Int) {
    val colors = PlaylyTheme.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(colors.accent.copy(alpha = 0.32f), colors.element))),
        contentAlignment = Alignment.Center,
    ) { PlaylyIcon(icon, contentDescription = null, tint = colors.textPrimary, size = 24.dp) }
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
                Text(stringResource(R.string.action_see_all), style = PlaylyTheme.typography.label, color = PlaylyTheme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        contentPadding = shelfPadding(),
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

/** The user's playlists as cards; a tap opens the playlist. */
@Composable
private fun PlaylistShelf(playlists: List<PlaylistCard>, onOpen: (Long) -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = shelfPadding(),
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xxs),
    ) {
        items(playlists, key = { it.id }, contentType = { "playlist" }) { card ->
            MediaCard(
                title = card.name,
                subtitle = pluralStringResource(R.plurals.tracks_count, card.summary.trackCount, card.summary.trackCount),
                onClick = { onOpen(card.id) },
                cover = { size -> PlaylistCover(card.covers, card.coverUri, size = size) },
            )
        }
    }
}

/** A short note where a shelf will be once there is something to show. */
@Composable
private fun ShelfHint(text: String) {
    Text(
        text,
        style = PlaylyTheme.typography.subtitle,
        color = PlaylyTheme.colors.textMuted,
        modifier = Modifier.fillMaxWidth().padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xxs),
    )
}

/** Cards carry a small inner padding, so the shelf starts that much earlier to line up with the page. */
@Composable
private fun shelfPadding() = PaddingValues(horizontal = PlaylyTheme.spacing.page - PlaylyTheme.spacing.xxs)

@Composable
private fun AllTracksLink(count: Int, onClick: () -> Unit) {
    val colors = PlaylyTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.lg)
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

private val TILE_HEIGHT = 56.dp
private const val PRESSED_SCALE = 0.97f
private const val DISABLED_ALPHA = 0.45f
