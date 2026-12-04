package com.playly.player.ui.player

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import com.playly.player.designsystem.contentOn
import com.playly.player.designsystem.accentPaint
import com.playly.player.designsystem.animatedAccentColors
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import android.os.SystemClock
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.CompositionLocalProvider
import com.playly.player.designsystem.LocalPlaylyColors
import com.playly.player.core.ArtworkTint
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import com.playly.player.ui.screens.settings.EqualizerSheetHost
import com.playly.player.designsystem.components.KeepLtr
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.playback.PlaybackErrorKind
import com.playly.player.playback.PlaybackSource
import com.playly.player.ui.LocalSnackbarHostState
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.playly.player.playback.QueueNeighbors
import androidx.lifecycle.repeatOnLifecycle
import com.playly.player.R
import com.playly.player.core.formatClock
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.ui.actions.LocalTrackActions
import com.playly.player.ui.actions.TrackTarget
import com.playly.player.designsystem.components.AnimatedIcons
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylySeekBar
import com.playly.player.playback.NowPlaying
import com.playly.player.playback.PlaybackPosition
import com.playly.player.playback.PlaybackState
import com.playly.player.playback.RepeatMode
import kotlinx.coroutines.delay

/**
 * The full-screen player as a layer above the tabs: the list underneath keeps its scroll
 * position and state, and closing it (arrow, swipe down, Back) never touches playback.
 * It grows out of [PlayerLauncher.origin] and shrinks back into the mini-player.
 */
@Composable
fun PlayerOverlay(launcher: PlayerLauncher, viewModel: PlayerViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val hasTrack = state.nowPlaying != null
    val motion = PlaylyTheme.motion

    // The queue ran empty while the player was open: close rather than show an empty player.
    var hadTrack by remember { mutableStateOf(hasTrack) }
    LaunchedEffect(hasTrack) {
        if (hadTrack && !hasTrack && launcher.isOpen) launcher.close()
        hadTrack = hasTrack
    }

    val visible = launcher.isOpen && hasTrack

    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            // Rises from the mini-player at the bottom and sinks back into it; translation and
            // alpha only, so the large layer is never re-rasterised. Reduced motion: a fade.
            enter = if (motion.reduced) fadeIn(motion.fade()) else slideInVertically(motion.expand()) { it } + fadeIn(motion.fade(PlaylyMotion.DURATION_MEDIUM)),
            exit = if (motion.reduced) fadeOut(motion.fade()) else slideOutVertically(motion.exit()) { it } + fadeOut(motion.fade(PlaylyMotion.DURATION_EXIT)),
        ) {
            PlayerSheet(
                state,
                viewModel,
                onCollapse = launcher::close,
                backEnabled = visible,
                queueRequested = launcher.queueRequested,
                onQueueShown = launcher::queueShown,
            )
        }
    }
}

@Composable
private fun PlayerSheet(
    state: PlaybackState,
    viewModel: PlayerViewModel,
    onCollapse: () -> Unit,
    backEnabled: Boolean,
    queueRequested: Boolean,
    onQueueShown: () -> Unit,
) {
    // Keep showing the last track while the sheet animates away.
    val last = remember { mutableStateOf(state.nowPlaying) }
    state.nowPlaying?.let { last.value = it }
    val track = last.value ?: return

    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val reduced = motion.reduced
    var drag by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(0) }
    val pane = stringResource(R.string.playback_now_playing)
    // Predictive back: the player shrinks and sinks under the finger; letting go closes it.
    var back by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = backEnabled) { events ->
        try {
            events.collect { back = it.progress }
            onCollapse()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            animate(back, 0f, animationSpec = SettleSpec) { value, _ -> back = value }
            throw e
        }
    }

    // Queue, lyrics, speed or sleep timer sheet; the track menu lives in the shared TrackActionsHost (one sheet at a time, spec §12).
    var openSheet by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(queueRequested) {
        if (queueRequested) {
            openSheet = SHEET_QUEUE
            onQueueShown()
        }
    }
    val actions = LocalTrackActions.current

    // Optional cover tint (spec §10): a faint wash at the top, fading into the plain background.
    val tintEnabled by viewModel.artworkTint.collectAsStateWithLifecycle()
    val visualizer by viewModel.visualizer.collectAsStateWithLifecycle()
    val neighbors by viewModel.neighbors.collectAsStateWithLifecycle(initialValue = QueueNeighbors())
    // Saved as ARGB so a rotation keeps the cover colour instead of fading in from the default again.
    var tintArgb by rememberSaveable { mutableStateOf<Int?>(null) }
    val tint = tintArgb?.let { Color(it) }
    val top by animateColorAsState(
        targetValue = tint?.takeIf { tintEnabled }?.let { lerp(colors.background, it, TINT_STRENGTH) } ?: colors.background,
        animationSpec = motion.expand(),
        label = "playerTint",
    )
    val backdrop = Brush.verticalGradient(0f to top, TINT_FADE_END to colors.background)
    // The same cover colour, brightened, as the player's own accent (play button, seek bar, tiles).
    val dark = colors.background.luminance() < 0.5f
    val coverAccent = tint?.takeIf { tintEnabled }?.let { ArtworkTint.accentFrom(it.toArgb(), dark) }?.let { Color(it) }
    // A cover colour replaces the user's accent (and its gradient); stops, toning and angle all glide,
    // so going back to the gradient has no jump at the end.
    val playerColors = animatedAccentColors(
        base = colors,
        stops = coverAccent?.let { listOf(it) } ?: colors.accentStops.ifEmpty { listOf(colors.accent) },
        angle = colors.accentAngle,
        motion = motion,
    )

    // Swipe down closes; a short or slow drag springs back.
    val latestCollapse by rememberUpdatedState(onCollapse)
    val settle: suspend (Float) -> Unit = { velocity ->
        if (drag > height * DISMISS_FRACTION || velocity > DISMISS_VELOCITY) {
            latestCollapse()
        } else if (reduced) {
            drag = 0f
        } else {
            animate(drag, 0f, animationSpec = SettleSpec) { value, _ -> drag = value }
        }
    }
    val latestSettle by rememberUpdatedState(settle)
    // Only when the details overflow (tiny screen, huge font) does a part of the player scroll;
    // then a pull down at its top still moves the whole sheet, like the plain drag.
    val dismissScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (drag <= 0f || available.y >= 0f) return Offset.Zero
                val used = available.y.coerceAtLeast(-drag)
                drag += used
                return Offset(0f, used)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                drag += available.y
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drag <= 0f) return Velocity.Zero
                latestSettle(available.y)
                return available
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { height = it.height }
            .graphicsLayer {
                translationY = drag + if (reduced) 0f else back * size.height * BACK_SINK
                alpha = 1f - (drag / height.coerceAtLeast(1)).coerceIn(0f, 1f) * 0.4f - if (reduced) back * 0.3f else 0f
                if (!reduced && back > 0f) {
                    val s = 1f - back * BACK_SHRINK
                    scaleX = s
                    scaleY = s
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(BACK_CORNER * back)
                    clip = true
                }
            }
            .background(colors.background)
            .background(backdrop)
            .semantics { paneTitle = pane }
            // Taps on empty space must not reach the list underneath.
            .pointerInput(Unit) { detectTapGestures { } }
            .draggable(
                state = rememberDraggableState { delta -> drag = (drag + delta).coerceAtLeast(0f) },
                orientation = Orientation.Vertical,
                onDragStopped = { velocity -> latestSettle(velocity) },
            ),
    ) {
        if (tintEnabled) PlayerBackdrop(track)
        CompositionLocalProvider(LocalPlaylyColors provides playerColors) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            val spacing = PlaylyTheme.spacing
            val onTint: ((Color?) -> Unit)? = if (tintEnabled) { color -> tintArgb = color?.toArgb() } else null
            val openMenu = {
                actions?.open(TrackTarget(track.trackId, track.title, track.artist, track.artwork, queueActions = false))
                Unit
            }
            val showSpectrum = visualizerShown(visualizer)
            val density = LocalDensity.current
            val coverShape = PlaylyTheme.shapes.large
            val coverArt: @Composable (Dp, Boolean) -> Unit = { box, clip ->
                // With the visualizer on, the cover gives up a ring of its box for the spectrum
                // around it, so the bars never overlap the cover nor leave the layout's bounds.
                val ring = if (showSpectrum) VisualizerRules.ring(box) else 0.dp
                val art = box - ring * 2
                Box(Modifier.size(box), contentAlignment = Alignment.Center) {
                if (showSpectrum) {
                    val corner = with(density) {
                        coverShape.topStart.toPx(androidx.compose.ui.geometry.Size(art.toPx(), art.toPx()), density).toDp()
                    }
                    PlayerVisualizer(
                        visualizer,
                        playing = !state.showPlayButton,
                        ring = ring,
                        corner = corner,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                ArtworkGestures(
                    artSize = art,
                    previous = neighbors.previous,
                    next = neighbors.next,
                    currentTrackId = track.trackId,
                    preload = neighbors.preload,
                    onNext = viewModel::next,
                    onPrevious = viewModel::previousTrack,
                    onLike = { viewModel.setFavorite(track.trackId, true) },
                    // Beside the details pane the neighbours slide inside the cover's own frame.
                    clip = clip,
                ) { swipedIn -> PlayerArtwork(track, art, onTint, playing = !state.showPlayButton, swipedIn = swipedIn) }
                }
            }
            // Landscape: cover on the left at full height, everything else on the right. Only when
            // both fit (not in a narrow split screen), otherwise the portrait layout is used.
            val landscapeArt = minOf(maxHeight - spacing.md * 2, maxWidth * 0.45f, maxWidth - spacing.xl * 3 - MIN_PANE)
            val twoPane = maxWidth > maxHeight && landscapeArt >= MIN_ART
            if (twoPane) {
                val paneWidth = maxWidth - landscapeArt - spacing.xl * 3
                val layout = DetailsLayout(compactControls = paneWidth < COMPACT_WIDTH || maxHeight < 420.dp, tight = true)
                Row(Modifier.fillMaxSize().padding(horizontal = spacing.xl)) {
                    Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.Center) { coverArt(landscapeArt, true) }
                    Spacer(Modifier.width(spacing.xl))
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        PlayerTopBar(state, onCollapse, onQueue = { openSheet = SHEET_QUEUE }, height = TOP_BAR_COMPACT, edgeAligned = true)
                        FitOrScroll(dismissScroll, Modifier.weight(1f)) {
                            Column(Modifier.fillMaxWidth().padding(bottom = spacing.xs)) {
                                PlayerDetails(track, state, viewModel, openMenu, onSheet = { openSheet = it }, layout = layout)
                            }
                        }
                    }
                }
            } else {
                val tight = maxHeight < 640.dp || LocalDensity.current.fontScale >= 1.5f
                val layout = DetailsLayout(compactControls = maxWidth < COMPACT_WIDTH, tight = tight)
                Column(Modifier.fillMaxSize()) {
                    PlayerTopBar(state, onCollapse, onQueue = { openSheet = SHEET_QUEUE })
                    FitOrScroll(dismissScroll, Modifier.weight(1f)) { viewport ->
                        CoverOverDetails(
                            viewport = viewport,
                            gap = if (tight) spacing.lg else spacing.xxl,
                            modifier = Modifier.padding(horizontal = spacing.xl),
                            cover = { coverArt(it, false) },
                            details = { PlayerDetails(track, state, viewModel, openMenu, onSheet = { openSheet = it }, layout = layout) },
                        )
                    }
                }
            }
        }
        }
    }

    val dismiss = { openSheet = null }
    when (openSheet) {
        SHEET_QUEUE -> PlayerQueue(state.shuffle, viewModel, onDismiss = dismiss)
        SHEET_LYRICS -> {
            val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
            LyricsSheet(
                track, lyrics, state.position, onEdit = { openSheet = SHEET_LYRICS_EDIT }, onSeek = viewModel::seekTo, onDismiss = dismiss,
                onFullScreen = { openSheet = SHEET_LYRICS_FULL },
            )
        }
        SHEET_LYRICS_FULL -> {
            val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
            LyricsFullScreen(track, lyrics, state.position, tint = tint, onSeek = viewModel::seekTo, onClose = { openSheet = SHEET_LYRICS })
        }
        SHEET_LYRICS_EDIT -> {
            val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
            LyricsEditor(
                track = track,
                lyrics = lyrics,
                position = state.position,
                playing = !state.showPlayButton,
                actions = remember(viewModel) {
                    LyricsEditorActions(
                        onTogglePlay = viewModel::togglePlayPause,
                        onSeek = viewModel::seekTo,
                        onSave = viewModel::saveLyrics,
                        onRevert = viewModel::revertLyrics,
                    )
                },
                // Back to the text it was opened from.
                onClose = { openSheet = SHEET_LYRICS },
            )
        }
        SHEET_SPEED -> SpeedSheet(state.speed, onSpeed = viewModel::setSpeed, onDismiss = dismiss)
        SHEET_SLEEP -> SleepTimerSheet(
            timer = state.sleepTimer,
            actions = remember(viewModel) {
                SleepTimerActions(
                    onStart = viewModel::startSleepTimer,
                    onExtend = viewModel::extendSleepTimer,
                    onEndOfTrack = viewModel::sleepAtEndOfTrack,
                    onCancel = viewModel::cancelSleepTimer,
                )
            },
            onDismiss = dismiss,
        )
        SHEET_EQUALIZER -> EqualizerSheetHost(onDismiss = dismiss)
    }
}

@Composable
private fun PlayerQueue(shuffle: Boolean, viewModel: PlayerViewModel, onDismiss: () -> Unit) {
    val queue by viewModel.queue.collectAsStateWithLifecycle(initialValue = null)
    val edits = remember(viewModel) {
        QueueEdits(
            onPlay = viewModel::playQueueEntry,
            onMove = viewModel::moveQueueItem,
            onRemove = viewModel::removeFromQueue,
            onClear = viewModel::clearUpcoming,
        )
    }
    QueueSheet(queue, shuffle, edits, onDismiss = onDismiss)
}

@Composable
private fun PlayerTopBar(
    state: PlaybackState,
    onCollapse: () -> Unit,
    onQueue: () -> Unit,
    height: Dp = TOP_BAR,
    /** In the landscape pane the buttons line up with the details instead of the screen edge. */
    edgeAligned: Boolean = false,
) {
    // A minimum, not a fixed height: at a large font the two caption lines need more.
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .padding(horizontal = if (edgeAligned) 0.dp else PlaylyTheme.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylyIconButton(R.drawable.ic_expand_more, stringResource(R.string.player_collapse), onCollapse, iconSize = 28.dp)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                sourceLabel(state.source),
                style = PlaylyTheme.typography.caption,
                color = PlaylyTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            // In shuffle the queue index is not the play order, so a "12 of 40" would mislead.
            if (!state.shuffle && state.queueSize > 1) {
                Text(
                    stringResource(R.string.player_queue_position, state.queueIndex + 1, state.queueSize),
                    style = PlaylyTheme.typography.label,
                    color = PlaylyTheme.colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
        PlaylyIconButton(R.drawable.ic_queue_music, stringResource(R.string.player_open_queue), onQueue)
    }
}

/** "All tracks", "Recently played", "Search: “…”"; plain "Now playing" for a foreign queue. */
@Composable
private fun sourceLabel(source: PlaybackSource?): String = when (source?.kind) {
    PlaybackSource.Kind.AllTracks -> stringResource(R.string.all_tracks)
    PlaybackSource.Kind.Recent -> stringResource(R.string.home_recent)
    PlaybackSource.Kind.Favorites -> stringResource(R.string.favorites_title)
    PlaybackSource.Kind.Search -> source.label?.let { stringResource(R.string.player_source_search, it) }
        ?: stringResource(R.string.playback_now_playing)
    PlaybackSource.Kind.Playlist -> source.label?.let { stringResource(R.string.player_source_playlist, it) }
        ?: stringResource(R.string.nav_playlists)
    PlaybackSource.Kind.Album -> source.label?.let { stringResource(R.string.player_source_album, it) }
        ?: stringResource(R.string.library_tab_albums)
    PlaybackSource.Kind.Artist -> source.label?.let { stringResource(R.string.player_source_artist, it) }
        ?: stringResource(R.string.library_tab_artists)
    PlaybackSource.Kind.Genre -> source.label?.let { stringResource(R.string.player_source_genre, it) }
        ?: stringResource(R.string.library_tab_genres)
    PlaybackSource.Kind.Folder -> source.label?.let { stringResource(R.string.player_source_folder, it) }
        ?: stringResource(R.string.library_tab_folders)
    null -> stringResource(R.string.playback_now_playing)
}

@Composable
private fun PlayerDetails(
    track: NowPlaying,
    state: PlaybackState,
    viewModel: PlayerViewModel,
    onMenu: () -> Unit,
    onSheet: (String) -> Unit,
    layout: DetailsLayout,
) {
    val motion = PlaylyTheme.motion
    val favorite by viewModel.isFavorite.collectAsStateWithLifecycle()
    val equalizerOn by viewModel.equalizerOn.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(
            targetState = track,
            contentKey = { it.trackId },
            transitionSpec = {
                // Desktop: the old title leaves upwards, the new one rises from below.
                if (motion.reduced) {
                    fadeIn(motion.fade()) togetherWith fadeOut(motion.fade())
                } else {
                    (fadeIn(motion.fade(PlaylyMotion.DURATION_MEDIUM)) + slideInVertically(motion.enter()) { it / 3 }) togetherWith
                        (fadeOut(motion.fade()) + slideOutVertically(motion.exit()) { -it / 4 })
                }
            },
            label = "playerTitle",
            modifier = Modifier.weight(1f),
        ) { shown ->
            Column(Modifier.fillMaxWidth()) {
                // One line, so the controls below stay put from track to track; a long title scrolls.
                Text(
                    shown.title,
                    style = PlaylyTheme.typography.display,
                    color = PlaylyTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = if (motion.reduced) TextOverflow.Ellipsis else TextOverflow.Clip,
                    modifier = if (motion.reduced) Modifier else Modifier.basicMarquee(initialDelayMillis = MARQUEE_DELAY_MS, repeatDelayMillis = MARQUEE_DELAY_MS),
                )
                Spacer(Modifier.height(PlaylyTheme.spacing.xxs))
                val subtitle = listOfNotNull(shown.artist, shown.album).filter { it.isNotBlank() }.joinToString(" · ")
                Text(
                    subtitle.ifEmpty { stringResource(R.string.unknown_artist) },
                    style = PlaylyTheme.typography.body,
                    color = PlaylyTheme.colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LikeButton(favorite) { viewModel.setFavorite(track.trackId, !favorite) }
        PlaylyIconButton(R.drawable.ic_more_vert, stringResource(R.string.player_track_menu), onMenu)
    }
    val spacing = PlaylyTheme.spacing
    PlayerIssue(state.issue, track.title, onRetry = viewModel::retry)
    Spacer(Modifier.height(if (layout.tight) spacing.sm else spacing.lg))
    PlayerProgress(state.position, onSeek = viewModel::seekTo)
    Spacer(Modifier.height(if (layout.tight) spacing.xxs else spacing.sm))
    PlayerControls(state, viewModel, compact = layout.compactControls)
    Spacer(Modifier.height(if (layout.tight) spacing.xs else spacing.md))
    PlayerExtrasRow(
        compact = layout.tight,
        speed = state.speed,
        sleepTimer = state.sleepTimer,
        onLyrics = { onSheet(SHEET_LYRICS) },
        onSpeed = { onSheet(SHEET_SPEED) },
        onSleepTimer = { onSheet(SHEET_SLEEP) },
        equalizerOn = equalizerOn,
        onEqualizer = { onSheet(SHEET_EQUALIZER) },
    )
}

/**
 * The track failed and nothing else could start: say why, in place, with a way out (spec §9).
 * Announced politely by TalkBack; disappears as soon as the player tries again.
 */
@Composable
private fun PlayerIssue(issue: PlaybackErrorKind?, title: String, onRetry: () -> Unit) {
    val motion = PlaylyTheme.motion
    val colors = PlaylyTheme.colors
    val last = remember { mutableStateOf(issue) }
    if (issue != null) last.value = issue
    AnimatedVisibility(
        visible = issue != null,
        enter = fadeIn(motion.enter()) + expandVertically(motion.enter()),
        exit = fadeOut(motion.exit()) + shrinkVertically(motion.exit()),
    ) {
        val kind = last.value ?: return@AnimatedVisibility
        val reason = when (kind) {
            PlaybackErrorKind.Missing -> R.string.playback_error_missing
            PlaybackErrorKind.NoAccess -> R.string.playback_error_no_access
            PlaybackErrorKind.Unsupported -> R.string.playback_error_unsupported
            PlaybackErrorKind.Damaged -> R.string.playback_error_damaged
            PlaybackErrorKind.Other -> R.string.playback_error_other
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = PlaylyTheme.spacing.sm)
                .clip(PlaylyTheme.shapes.medium)
                .background(colors.surfaceRaised)
                .padding(start = PlaylyTheme.spacing.md, end = PlaylyTheme.spacing.xxs, top = PlaylyTheme.spacing.xxs, bottom = PlaylyTheme.spacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
        ) {
            PlaylyIcon(R.drawable.ic_error, contentDescription = null, tint = colors.danger, size = 20.dp)
            Text(
                stringResource(reason, title),
                style = PlaylyTheme.typography.subtitle,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            PlaylyButton(stringResource(R.string.player_retry), onClick = onRetry, style = PlaylyButtonStyle.Text)
        }
    }
}

/**
 * Reads the clock only here: the bar picks up each tick in its draw phase, and the time text
 * recomposes once a second, so the ticking position recomposes nothing else.
 */
@Composable
private fun PlayerProgress(position: PlaybackPosition, onSeek: (Long) -> Unit) {
    val live = rememberLiveClock(position)
    val duration = position.durationMs
    var scrub by remember { mutableStateOf<Float?>(null) }
    // After a seek, hold the target until the player reports its new position (no jump back).
    var pendingSeek by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(position) { pendingSeek = null }

    val shown = remember(live, duration) {
        derivedStateOf {
            (scrub?.let { (it * duration).toLong() } ?: pendingSeek ?: live.value).coerceIn(0, duration.coerceAtLeast(0))
        }
    }
    val shownSeconds by remember(shown) { derivedStateOf { shown.value / 1000 } }
    val shownText = formatClock(shownSeconds * 1000)
    val durationText = if (duration > 0) formatClock(duration) else "--:--"
    KeepLtr {
        Column(Modifier.fillMaxWidth()) {
            PlaylySeekBar(
                fraction = { if (duration > 0) shown.value.toFloat() / duration else 0f },
                onScrub = { scrub = it },
                onSeek = { f ->
                    scrub = null
                    val target = (f * duration).toLong()
                    pendingSeek = target
                    onSeek(target)
                },
                contentDescription = stringResource(R.string.player_seek),
                stateDescription = stringResource(R.string.player_position_of, shownText, durationText),
                enabled = duration > 0,
            )
            Row(Modifier.fillMaxWidth()) {
                Text(shownText, style = PlaylyTheme.typography.caption, color = PlaylyTheme.colors.textMuted)
                Spacer(Modifier.weight(1f))
                Text(durationText, style = PlaylyTheme.typography.caption, color = PlaylyTheme.colors.textMuted)
            }
        }
    }
}

/**
 * The live position from a snapshot, refreshed a few times a second only while audio advances
 * and the app is visible: a stopped screen or a paused track runs no timer.
 */
@Composable
internal fun rememberLivePosition(position: PlaybackPosition): Long = rememberLiveClock(position).value

/**
 * Same as [rememberLivePosition], but as a [State]: read it in a draw or layout lambda and the
 * ticks skip composition entirely.
 */
@Composable
internal fun rememberLiveClock(position: PlaybackPosition): State<Long> {
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(position, lifecycle) {
        now.longValue = SystemClock.elapsedRealtime()
        if (!position.advancing) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now.longValue = SystemClock.elapsedRealtime()
                delay(TICK_MS)
            }
        }
    }
    return remember(position) { derivedStateOf { position.at(now.longValue) } }
}

@Composable
private fun PlayerControls(state: PlaybackState, viewModel: PlayerViewModel, compact: Boolean) {
    // On a narrow pane (small phone, landscape side) the row shrinks instead of squeezing repeat.
    val skipSize = if (compact) 48.dp else 56.dp
    val skipIcon = if (compact) 32.dp else 36.dp
    KeepLtr {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeButton(
                icon = R.drawable.ic_shuffle,
                active = state.shuffle,
                description = stringResource(if (state.shuffle) R.string.playback_shuffle_on else R.string.playback_shuffle_off),
                onClick = viewModel::toggleShuffle,
            )
            NudgeIconButton(
                R.drawable.ic_skip_previous,
                stringResource(R.string.player_previous),
                viewModel::previous,
                direction = -1f,
                enabled = state.hasPrevious,
                iconSize = skipIcon,
                size = skipSize,
            )
            PlayPauseButton(
                showPlay = state.showPlayButton,
                buffering = state.isBuffering && !state.showPlayButton,
                onClick = viewModel::togglePlayPause,
                size = if (compact) PLAY_BUTTON_COMPACT else PLAY_BUTTON,
            )
            NudgeIconButton(
                R.drawable.ic_skip_next,
                stringResource(R.string.player_next),
                viewModel::next,
                direction = 1f,
                enabled = state.hasNext,
                iconSize = skipIcon,
                size = skipSize,
            )
            val (repeatIcon, repeatLabel) = when (state.repeat) {
                RepeatMode.Off -> R.drawable.ic_repeat to R.string.playback_repeat_off
                RepeatMode.All -> R.drawable.ic_repeat to R.string.playback_repeat_all
                RepeatMode.One -> R.drawable.ic_repeat_one to R.string.playback_repeat_one
            }
            ModeButton(
                icon = repeatIcon,
                active = state.repeat != RepeatMode.Off,
                description = stringResource(repeatLabel),
                onClick = viewModel::cycleRepeat,
            )
        }
    }
}

/** Shuffle / repeat: the state shows by brightness and a dot, not by colour alone. */
@Composable
private fun ModeButton(icon: Int, active: Boolean, description: String, onClick: () -> Unit) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val tint by animateColorAsState(
        targetValue = if (active) colors.textPrimary else colors.textMuted,
        animationSpec = motion.tint(),
        label = "modeTint",
    )
    // The dot grows in (with a little overshoot) or shrinks away instead of blinking.
    val dot by animateFloatAsState(if (active) 1f else 0f, motion.pop(), label = "modeDot")
    val dotColor = colors.textPrimary
    Column(
        Modifier
            .size(PlaylyTheme.spacing.minTouch)
            .clip(PlaylyTheme.shapes.pill)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Each switch pops the icon; repeat ↔ repeat-one cross-fades between the two drawings.
        Crossfade(icon, animationSpec = motion.fade(), label = "modeIcon", modifier = Modifier.popOnChange(icon to active)) { shown ->
            PlaylyIcon(shown, contentDescription = null, tint = tint, playOn = active)
        }
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .size(4.dp)
                .graphicsLayer {
                    scaleX = dot
                    scaleY = dot
                    alpha = dot.coerceIn(0f, 1f)
                }
                .clip(PlaylyTheme.shapes.pill)
                .background(dotColor),
        )
    }
}

@Composable
private fun PlayPauseButton(showPlay: Boolean, buffering: Boolean, onClick: () -> Unit, size: Dp) {
    val colors = PlaylyTheme.colors
    val playMotion = PlaylyTheme.motion
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = PlaylyTheme.motion.press(),
        label = "playScale",
    )
    val label = stringResource(if (showPlay) R.string.player_play else R.string.player_pause)
    // Local files are usually ready within a frame or two: show "loading" only when it lasts,
    // so a normal track change never blinks a spinner.
    var showSpinner by remember { mutableStateOf(false) }
    LaunchedEffect(buffering) {
        if (buffering) delay(BUFFERING_SPINNER_DELAY_MS)
        showSpinner = buffering
    }
    val loading = stringResource(R.string.player_buffering)
    Box(Modifier.size(size + 8.dp), contentAlignment = Alignment.Center) {
        if (showSpinner) {
            if (PlaylyTheme.motion.reduced) {
                CircularProgressIndicator(progress = { 0.25f }, modifier = Modifier.fillMaxSize(), color = colors.textSecondary, strokeWidth = 2.dp, trackColor = Color.Transparent)
            } else {
                CircularProgressIndicator(modifier = Modifier.fillMaxSize(), color = colors.textSecondary, strokeWidth = 2.dp, trackColor = Color.Transparent)
            }
        }
        Box(
            Modifier
                .size(size)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(PlaylyTheme.shapes.pill)
                .background(colors.accentPaint)
                .clickable(
                    interactionSource = interaction,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics {
                    contentDescription = label
                    if (showSpinner) stateDescription = loading
                },
            contentAlignment = Alignment.Center,
        ) {
            val iconSize = if (size < PLAY_BUTTON) 32.dp else 36.dp
            if (!playMotion.reduced && AnimatedIcons.specFor(R.drawable.ic_play) != null) {
                // 2.1: as in the mini-player, the icon's own motion (play pops, pause grows) marks the switch.
                PlaylyIcon(
                    if (showPlay) R.drawable.ic_play else R.drawable.ic_pause,
                    contentDescription = null,
                    tint = colors.onAccent,
                    size = iconSize,
                    playOn = showPlay,
                )
                return@Box
            }
            AnimatedContent(
                targetState = showPlay,
                transitionSpec = {
                    (fadeIn(playMotion.fade()) + scaleIn(playMotion.pop(), initialScale = 0.6f)) togetherWith
                        (fadeOut(playMotion.fade()) + scaleOut(playMotion.exit(), targetScale = 0.6f))
                },
                label = "playIcon",
            ) { play ->
                PlaylyIcon(
                    if (play) R.drawable.ic_play else R.drawable.ic_pause,
                    contentDescription = null,
                    tint = colors.onAccent,
                    size = iconSize,
                )
            }
        }
    }
}

private val TOP_BAR = 64.dp
private val TOP_BAR_COMPACT = 48.dp
/** Below this the big cover is dropped rather than shown as a stamp. */
private val MIN_ART = 140.dp
/** The portrait cover stops growing here (tablets, foldables). */
private val MAX_ART = 480.dp
/** The landscape details pane needs at least this much width next to the cover. */
private val MIN_PANE = 300.dp
/** Narrower than this, the transport row uses its compact sizes. */
private val COMPACT_WIDTH = 340.dp
private const val MARQUEE_DELAY_MS = 2_000
private const val SHEET_QUEUE = "queue"
private const val SHEET_SPEED = "speed"
private const val SHEET_LYRICS = "lyrics"
private const val SHEET_LYRICS_EDIT = "lyricsEdit"
private const val SHEET_LYRICS_FULL = "lyricsFull"
private const val SHEET_SLEEP = "sleep"
private const val SHEET_EQUALIZER = "equalizer"
private val PLAY_BUTTON = 72.dp
private val PLAY_BUTTON_COMPACT = 64.dp
private const val BUFFERING_SPINNER_DELAY_MS = 400L
/** How much of the cover tint reaches the top of the player (0 = none). */
private const val TINT_STRENGTH = 0.22f
/** Fraction of the height where the tint has faded into the plain background. */
private const val TINT_FADE_END = 0.7f
private const val TICK_MS = 250L
private const val DISMISS_FRACTION = 0.22f
private const val DISMISS_VELOCITY = 1800f
private val SettleSpec = androidx.compose.animation.core.tween<Float>(
    durationMillis = PlaylyMotion.DURATION_MEDIUM,
    easing = PlaylyMotion.Standard,
)

private const val BACK_SHRINK = 0.1f
private const val BACK_SINK = 0.06f
private val BACK_CORNER = 28.dp

/** How the details block is spaced: [tight] on short screens or at a large font. */
@Immutable
private data class DetailsLayout(val compactControls: Boolean, val tight: Boolean)

/**
 * Lays out [content] at least as tall as the space it gets. It scrolls only when it really
 * overflows (tiny screen, huge font); otherwise vertical drags stay with the sheet's
 * swipe-to-close. [connection] hands pulls past the top back to that swipe.
 */
@Composable
private fun FitOrScroll(
    connection: NestedScrollConnection,
    modifier: Modifier = Modifier,
    content: @Composable (viewport: Dp) -> Unit,
) {
    val scroll = rememberScrollState()
    var overflow by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val viewportPx = constraints.maxHeight
        val viewport = maxHeight
        Box(
            Modifier
                .fillMaxSize()
                .nestedScroll(connection)
                .verticalScroll(scroll, enabled = overflow, overscrollEffect = null),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = viewport)
                    .onSizeChanged { overflow = it.height > viewportPx },
                contentAlignment = Alignment.Center,
            ) { content(viewport) }
        }
    }
}

/**
 * Portrait: the details at their natural height, the cover as large as what is left allows
 * (square, at most [MAX_ART]). With too little room left there is no big cover at all: the
 * details centre alone (and scroll in [FitOrScroll] if even they do not fit).
 */
@Composable
private fun CoverOverDetails(
    viewport: Dp,
    gap: Dp,
    modifier: Modifier,
    cover: @Composable (Dp) -> Unit,
    details: @Composable () -> Unit,
) {
    SubcomposeLayout(modifier.fillMaxWidth()) { constraints ->
        val width = constraints.maxWidth
        val loose = Constraints(minWidth = width, maxWidth = width)
        val detailPlaceables = subcompose(SLOT_DETAILS) { Column(Modifier.fillMaxWidth()) { details() } }.map { it.measure(loose) }
        val detailsHeight = detailPlaceables.sumOf { it.height }
        val viewportPx = viewport.roundToPx()
        val gapPx = gap.roundToPx()
        val edge = PADDING_EDGE.roundToPx()
        val art = minOf(width, viewportPx - detailsHeight - gapPx - edge * 2, MAX_ART.roundToPx())
        val coverPlaceables = if (art >= MIN_ART.roundToPx()) {
            val artDp = art.toDp()
            subcompose(SLOT_COVER) { cover(artDp) }.map { it.measure(Constraints.fixed(art, art)) }
        } else {
            emptyList()
        }
        val coverHeight = if (coverPlaceables.isEmpty()) 0 else art + gapPx
        val contentHeight = coverHeight + detailsHeight
        val total = maxOf(viewportPx, contentHeight + edge * 2)
        layout(width, total) {
            // Slightly above the middle, as with the old 1 : 1.2 spacer weights.
            var y = ((total - contentHeight) * 0.45f).toInt()
            coverPlaceables.forEach { it.placeRelative((width - art) / 2, y) }
            y += coverHeight
            detailPlaceables.forEach {
                it.placeRelative(0, y)
                y += it.height
            }
        }
    }
}

private const val SLOT_COVER = "cover"
private const val SLOT_DETAILS = "details"
private val PADDING_EDGE = 12.dp
