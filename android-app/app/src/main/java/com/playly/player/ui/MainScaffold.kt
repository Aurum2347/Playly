package com.playly.player.ui

import com.playly.player.designsystem.components.riseCount
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.playly.player.designsystem.appear
import androidx.navigation.NavBackStackEntry
import com.playly.player.designsystem.PlaylyTransitions
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.playly.player.designsystem.components.LocalPlaybackActive
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.NavGraphBuilder
import com.playly.player.designsystem.ListEntrance
import com.playly.player.designsystem.LocalListEntrance
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.ui.actions.LocalTrackActions
import com.playly.player.ui.actions.TrackActionsHost
import com.playly.player.ui.actions.TrackActionsViewModel
import com.playly.player.ui.navigation.HomeGraph
import com.playly.player.ui.navigation.HomeRoute
import com.playly.player.ui.navigation.RecentRoute
import com.playly.player.ui.navigation.StatsRoute
import com.playly.player.ui.screens.stats.StatsScreen
import com.playly.player.ui.navigation.LibraryRoute
import com.playly.player.ui.navigation.AddTracksRoute
import com.playly.player.ui.navigation.FavoritesRoute
import com.playly.player.ui.navigation.DuplicatesRoute
import com.playly.player.ui.navigation.ErrorLogRoute
import com.playly.player.ui.navigation.LicensesRoute
import com.playly.player.ui.navigation.LanguageRoute
import com.playly.player.ui.navigation.BackdropRoute
import com.playly.player.ui.screens.backdrop.BackdropEditorScreen
import com.playly.player.ui.screens.about.ErrorLogScreen
import com.playly.player.ui.screens.about.LicensesScreen
import com.playly.player.ui.screens.settings.LanguageScreen
import com.playly.player.ui.screens.duplicates.DuplicatesScreen
import com.playly.player.ui.screens.favorites.FavoritesScreen
import com.playly.player.ui.navigation.PlaylistRoute
import com.playly.player.ui.navigation.PlaylistsRoute
import com.playly.player.ui.navigation.SearchRoute
import com.playly.player.ui.navigation.SettingsRoute
import com.playly.player.ui.navigation.TopLevelDestination
import com.playly.player.ui.screens.library.HomeScreen
import com.playly.player.ui.player.MiniPlayer
import com.playly.player.ui.player.MiniPlayerRules
import com.playly.player.ui.player.LocalPlayerLauncher
import com.playly.player.ui.player.PlayerLauncher
import com.playly.player.ui.player.CoverFlightLayer
import com.playly.player.ui.player.PlayerOverlay
import com.playly.player.ui.player.PlayerViewModel
import com.playly.player.ui.screens.library.LibraryScreen
import com.playly.player.ui.screens.library.RecentScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.playly.player.ui.screens.playlists.AddTracksScreen
import com.playly.player.ui.screens.playlists.PlaylistScreen
import com.playly.player.ui.screens.playlists.PlaylistsScreen
import com.playly.player.ui.screens.search.SearchScreen
import com.playly.player.ui.screens.settings.SettingsScreen

/**
 * Bottom navigation shell with the full-screen player layered on top. While a track is current
 * the mini-player sits above the bottom navigation on every page (spec §9); the player opens
 * from it, from the notification ([openPlayerRequest]) or, if the user wants, whenever a track starts.
 */
@Composable
fun MainScaffold(
    openLibrary: Boolean,
    onLibraryOpened: () -> Unit,
    openPlayerRequest: Boolean,
    onPlayerRequestHandled: () -> Unit,
    openPlayerOnPlay: Boolean,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val onTopLevel = TopLevelDestination.entries.any { destination.isIn(it) }
    val motion = PlaylyTheme.motion

    val playerViewModel: PlayerViewModel = viewModel(factory = PlayerViewModel.Factory)
    // Activity-scoped: an open track sheet survives rotation and tab switches.
    val trackActions: TrackActionsViewModel = viewModel(factory = TrackActionsViewModel.Factory)
    val badgeState = playerViewModel.badge.collectAsStateWithLifecycle()
    val badge by badgeState
    // Read only by the "now playing" bars of the current row, so play/pause redraws one row.
    val playbackActive = remember(badgeState) { derivedStateOf { badgeState.value?.isPlaying == true } }
    val launcher = rememberSaveable(saver = PlayerLauncher.Saver) { PlayerLauncher() }
    SideEffect { launcher.openOnPlay = openPlayerOnPlay }
    val playerVisible = launcher.isOpen && badge != null
    // The background editor is a full-screen preview with its own mock mini-player.
    val miniVisible = badge != null && destination?.hasRoute(BackdropRoute::class) != true

    LaunchedEffect(openPlayerRequest) {
        if (!openPlayerRequest) return@LaunchedEffect
        // From the notification. On a cold start the session needs a moment to report its track;
        // if none arrives, drop the request instead of popping the player up later.
        val ready = withTimeoutOrNull(PLAYER_REQUEST_TIMEOUT_MS) { snapshotFlow { badgeState.value != null }.first { it } }
        if (ready != null) launcher.open()
        onPlayerRequestHandled()
    }

    LaunchedEffect(openLibrary) {
        if (openLibrary) {
            nav.navigateToTopLevel(TopLevelDestination.Library)
            onLibraryOpened()
        }
    }

    val openSettings = dropUnlessResumed { nav.navigate(SettingsRoute) { launchSingleTop = true } }
    val openPlaylists = dropUnlessResumed { nav.navigateToTopLevel(TopLevelDestination.Playlists) }
    val openLibrary = dropUnlessResumed { nav.navigateToTopLevel(TopLevelDestination.Library) }
    val openRecent = dropUnlessResumed { nav.navigate(RecentRoute) { launchSingleTop = true } }
    val openStats = dropUnlessResumed { nav.navigate(StatsRoute) { launchSingleTop = true } }
    val openFavorites = dropUnlessResumed { nav.navigate(FavoritesRoute) { launchSingleTop = true } }
    val openDuplicates = dropUnlessResumed { nav.navigate(DuplicatesRoute) { launchSingleTop = true } }
    val openErrorLog = dropUnlessResumed { nav.navigate(ErrorLogRoute) { launchSingleTop = true } }
    val openLicenses = dropUnlessResumed { nav.navigate(LicensesRoute) { launchSingleTop = true } }
    val openLanguage = dropUnlessResumed { nav.navigate(LanguageRoute) { launchSingleTop = true } }
    val openBackdrop = dropUnlessResumed { nav.navigate(BackdropRoute) { launchSingleTop = true } }
    val goBack = dropUnlessResumed { nav.popBackStack() }
    val openPlaylist: (Long) -> Unit = { id ->
        // Same guard as dropUnlessResumed: a second tap during the transition does nothing.
        if (nav.currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true) {
            nav.navigate(PlaylistRoute(id)) { launchSingleTop = true }
        }
    }
    val openAddTracks: (Long) -> Unit = { id ->
        if (nav.currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true) {
            nav.navigate(AddTracksRoute(id)) { launchSingleTop = true }
        }
    }

    CompositionLocalProvider(
        LocalPlayerLauncher provides launcher,
        LocalTrackActions provides trackActions,
        LocalPlaybackActive provides playbackActive,
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    // Under the open player the tabs are hidden from TalkBack, not only from sight.
                    .then(if (playerVisible) Modifier.clearAndSetSemantics { } else Modifier),
            ) {
                NavHost(
                    navController = nav,
                    startDestination = HomeGraph,
                    // Pages end above the mini-player; on pages without the bottom bar the
                    // mini-player takes the navigation-bar inset instead of the page.
                    modifier = Modifier
                        .weight(1f)
                        // Whatever sits below the screens (bottom bar, mini-player, the system bar under
                        // them) already covers that much of the keyboard, so imePadding inside a screen
                        // must not add it again: otherwise an empty strip rides above the keyboard.
                        .then(
                            if (miniVisible || onTopLevel) {
                                Modifier
                                    .consumeWindowInsets(WindowInsets.navigationBars)
                                    .consumeWindowInsets(PaddingValues(bottom = snackbarLift(onTopLevel, miniVisible)))
                            } else {
                                Modifier
                            },
                        ),
                    // Tab to tab: a cross-fade with a short rise; into a page and back: a slide.
                    enterTransition = { if (isTabSwitch()) PlaylyTransitions.tabEnter(motion) else PlaylyTransitions.pushEnter(motion) },
                    exitTransition = { if (isTabSwitch()) PlaylyTransitions.tabExit(motion) else PlaylyTransitions.pushExit(motion) },
                    popEnterTransition = { if (isTabSwitch()) PlaylyTransitions.tabEnter(motion) else PlaylyTransitions.popEnter(motion) },
                    popExitTransition = { if (isTabSwitch()) PlaylyTransitions.tabExit(motion) else PlaylyTransitions.popExit(motion) },
                ) {
                    navigation<HomeGraph>(startDestination = HomeRoute) {
                        screen<HomeRoute> {
                            HomeScreen(
                                onOpenPlaylist = openPlaylist,
                                onOpenPlaylists = openPlaylists,
                                onOpenSettings = openSettings,
                                onOpenRecent = openRecent,
                                onOpenFavorites = openFavorites,
                                onOpenLibrary = openLibrary,
                            )
                        }
                        screen<RecentRoute> { RecentScreen(onBack = goBack, onOpenStats = openStats) }
                        screen<StatsRoute> { StatsScreen(onBack = goBack) }
                    }
                    screen<LibraryRoute> {
                        LibraryScreen(onOpenSettings = openSettings, onOpenDuplicates = openDuplicates)
                    }
                    screen<DuplicatesRoute> { DuplicatesScreen(onBack = goBack) }
                    screen<PlaylistsRoute> { PlaylistsScreen(onOpenPlaylist = openPlaylist, onOpenFavorites = openFavorites) }
                    screen<FavoritesRoute> { FavoritesScreen(onBack = goBack) }
                    screen<PlaylistRoute> { PlaylistScreen(onBack = goBack, onAddTracks = openAddTracks) }
                    screen<AddTracksRoute> { AddTracksScreen(onBack = goBack) }
                    screen<SearchRoute> {
                        SearchScreen(onBack = goBack, onOpenPlaylist = openPlaylist)
                    }
                    screen<SettingsRoute> { SettingsScreen(onBack = goBack, onOpenErrorLog = openErrorLog, onOpenLicenses = openLicenses, onOpenBackdrop = openBackdrop, onOpenLanguage = openLanguage) }
                    screen<BackdropRoute> { BackdropEditorScreen(onBack = goBack) }
                    screen<ErrorLogRoute> { ErrorLogScreen(onBack = goBack) }
                    screen<LicensesRoute> { LicensesScreen(onBack = goBack) }
                    screen<LanguageRoute> { LanguageScreen(onBack = goBack) }
                }
                AnimatedVisibility(
                    visible = miniVisible,
                    enter = expandVertically(motion.standard()) + fadeIn(motion.enter()),
                    exit = shrinkVertically(motion.standard()) + fadeOut(motion.exit()),
                ) {
                    MiniPlayer(
                        playerViewModel,
                        launcher,
                        Modifier.then(if (onTopLevel) Modifier else Modifier.windowInsetsPadding(WindowInsets.navigationBars)),
                    )
                }
                // No size animation here: it would re-measure the pages under it on every frame
                // of a page transition. The bar appears at once and its content fades in.
                if (onTopLevel) {
                    PlaylyBottomBar(current = destination, onSelect = { nav.navigateToTopLevel(it) })
                }
            }
            PlayerOverlay(launcher, playerViewModel)
            CoverFlightLayer(launcher.flight, open = playerVisible, artwork = badge?.artwork, miniVisible = miniVisible)
            TrackActionsHost(trackActions)
            com.playly.player.ui.importing.TrackImportHost()
            com.playly.player.ui.transfer.PackExportHost()
            com.playly.player.ui.transfer.PackImportHost()
            PlaylySnackbarHost(
                hostState = LocalSnackbarHostState.current,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = if (playerVisible) 0.dp else snackbarLift(onTopLevel, miniVisible)),
            )
        }
    }
}

private const val PLAYER_REQUEST_TIMEOUT_MS = 5_000L

/** A destination whose first rows show up one after another the first time it opens. */
private inline fun <reified T : Any> NavGraphBuilder.screen(noinline content: @Composable () -> Unit) {
    composable<T> {
        val entrance = rememberSaveable(saver = ListEntrance.Saver) { ListEntrance() }
        CompositionLocalProvider(LocalListEntrance provides entrance, content = content)
    }
}

/** Snackbars show above the bottom bar and the mini-player (spec §9). */
@Composable
private fun snackbarLift(onTopLevel: Boolean, miniVisible: Boolean) =
    (if (onTopLevel) PlaylyTheme.spacing.bottomBarHeight else 0.dp) +
        (if (miniVisible) MiniPlayerRules.TOTAL_HEIGHT else 0.dp)

@Composable
private fun PlaylyBottomBar(current: NavDestination?, onSelect: (TopLevelDestination) -> Unit) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    Column(Modifier.fillMaxWidth().background(colors.elevated).appear(motion)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.borderFaint))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .height(PlaylyTheme.spacing.bottomBarHeight)
                .selectableGroup(),
        ) {
            TopLevelDestination.entries.forEach { destination ->
                val selected = current.isIn(destination)
                val tint by animateColorAsState(
                    targetValue = if (selected) colors.textPrimary else colors.textFaint,
                    animationSpec = motion.tint(),
                    label = "navTint",
                )
                // Desktop active nav item: a soft pill behind the icon that widens in. No
                // overshoot here: a pill wider than its cell, or one that vanishes in a jump, looks off.
                val pill by animateFloatAsState(if (selected) 1f else 0f, motion.standard(), label = "navPill")
                val pillColor = colors.selected
                // The press is felt on the icon (it dips), not as a ripple over the whole cell.
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val iconScale by animateFloatAsState(
                    targetValue = if (pressed) NAV_PRESSED_SCALE else 1f,
                    animationSpec = if (pressed) motion.press() else motion.pop(),
                    label = "navIcon",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = selected,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelect(destination) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = NAV_PILL_WIDTH, height = NAV_PILL_HEIGHT)
                            .drawBehind { drawNavPill(pill, pillColor) },
                        contentAlignment = Alignment.Center,
                    ) {
                        PlaylyIcon(
                            destination.icon,
                            contentDescription = null,
                            tint = tint,
                            size = 22.dp,
                            playOn = riseCount(selected),
                            modifier = Modifier.graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(destination.label), style = PlaylyTheme.typography.navLabel, color = tint, maxLines = 1)
                }
            }
        }
    }
}

private fun NavDestination?.isIn(destination: TopLevelDestination): Boolean =
    this?.hierarchy?.any { it.hasRoute(destination.route::class) } == true

/**
 * Standard tab switch: one copy of each tab, state saved and restored, back returns to Home.
 * Selecting the tab that is already open goes back to its first screen.
 */
fun NavController.navigateToTopLevel(destination: TopLevelDestination) {
    if (currentDestination.isIn(destination)) {
        popBackStack(destination.root, inclusive = false)
        return
    }
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Both ends are tab roots (bottom-bar switch or Back to Home), not pushed inside a tab. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch(): Boolean =
    initialState.destination.isTabRoot() && targetState.destination.isTabRoot()

private fun NavDestination.isTabRoot(): Boolean =
    TopLevelDestination.entries.any { hasRoute(it.root::class) }

/** The selected tab's pill, drawn only (no layout): fades in while it widens from 60 %. */
private fun DrawScope.drawNavPill(fraction: Float, color: Color) {
    val f = fraction.coerceIn(0f, 1f)
    if (f <= 0f) return
    val width = size.width * (NAV_PILL_START + (1 - NAV_PILL_START) * f)
    drawRoundRect(
        color = color.copy(alpha = color.alpha * f),
        topLeft = Offset((size.width - width) / 2, 0f),
        size = Size(width, size.height),
        cornerRadius = CornerRadius(size.height / 2),
    )
}

private val NAV_PILL_WIDTH = 60.dp
private val NAV_PILL_HEIGHT = 32.dp
private const val NAV_PILL_START = 0.6f
private const val NAV_PRESSED_SCALE = 0.86f
