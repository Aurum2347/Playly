package com.playly.player.ui

import com.playly.player.data.settings.BackdropKind
import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.ui.backdrop.BackdropLayers
import com.playly.player.ui.backdrop.rememberCoverBitmap
import com.playly.player.ui.backdrop.rememberWallpaperBitmap
import com.playly.player.data.settings.WallpaperStore
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.playly.player.data.settings.AccentChoice
import com.playly.player.data.settings.AppSettings
import com.playly.player.data.settings.CustomFontStore
import com.playly.player.data.settings.ListDensity
import com.playly.player.designsystem.PlaylyListStyle
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.ui.screens.onboarding.OnboardingScreen

@Composable
fun PlaylyRoot(appViewModel: AppViewModel = viewModel(factory = AppViewModel.Factory)) {
    val settings by appViewModel.appSettings.collectAsStateWithLifecycle()
    val openLibrary by appViewModel.openLibraryOnce.collectAsStateWithLifecycle()
    val openPlayer by appViewModel.openPlayerRequest.collectAsStateWithLifecycle()
    val systemAnimationsOff = rememberSystemAnimationsDisabled()
    val current = settings
    val context = LocalContext.current
    val fontFile = current?.customFontFile
    // A font that fails to load (file gone, unreadable) quietly falls back to the system font.
    val fontFamily = remember(fontFile) {
        CustomFontStore.fileIn(context, fontFile)?.let { file -> runCatching { FontFamily(Font(file)) }.getOrNull() }
    }

    val wallpaperFile = current?.wallpaperFile
    val wallpaper = remember(wallpaperFile) { WallpaperStore.fileIn(context, wallpaperFile) }
    val backdrop = current?.backdrop ?: BackdropStyle()
    val artwork by appViewModel.currentArtwork.collectAsStateWithLifecycle()
    // Only the picture the chosen kind needs is decoded; the cover follows the current track.
    val picture = when (backdrop.kind) {
        BackdropKind.Image -> rememberWallpaperBitmap(wallpaper)
        BackdropKind.Cover -> rememberCoverBitmap(artwork)
        else -> null
    }
    val backdropShown = BackdropRules.visible(backdrop, wallpaper != null)

    PlaylyTheme(
        fontFamily = fontFamily,
        surfaceAlpha = if (backdropShown) backdrop.uiOpacity else 1f,
        reduceMotion = systemAnimationsOff || current?.reduceMotion == true,
        accent = Color(current?.accentColor ?: current?.accent?.argb?.toInt() ?: AccentChoice.Neutral.argb.toInt()),
        accentStops = remember(current?.accentGradient) { current?.accentGradient?.colors?.map { Color(it) }.orEmpty() },
        accentAngle = current?.accentGradient?.angle ?: 0f,
        listStyle = PlaylyListStyle(
            compact = current?.listDensity == ListDensity.Compact,
            showArtwork = current?.listArtwork != false,
        ),
    ) {
        Box(Modifier.fillMaxSize().background(PlaylyTheme.colors.background)) {
            if (backdropShown) BackdropLayers(backdrop, picture) else com.playly.player.ui.backdrop.ParticlesLayer(backdrop)
            // Settings load from disk in a few milliseconds; show only the background meanwhile
            // so onboarding never flashes for returning users.
            if (current != null) RootContent(current, openLibrary, openPlayer, appViewModel)
        }
    }
}

@Composable
private fun RootContent(settings: AppSettings, openLibrary: Boolean, openPlayer: Boolean, appViewModel: AppViewModel) {
    val snackbar = remember { SnackbarHostState() }
    val motion = PlaylyTheme.motion
    CompositionLocalProvider(LocalSnackbarHostState provides snackbar) {
        CollectMessages(appViewModel.playbackMessages)
        AnimatedContent(
            targetState = settings.onboardingCompleted,
            transitionSpec = { fadeIn(motion.enter()) togetherWith fadeOut(motion.exit()) },
            label = "onboarding",
        ) { completed ->
            if (completed) {
                MainScaffold(
                    openLibrary = openLibrary,
                    onLibraryOpened = appViewModel::consumeOpenLibrary,
                    openPlayerRequest = openPlayer,
                    onPlayerRequestHandled = appViewModel::consumeOpenPlayer,
                    openPlayerOnPlay = settings.openPlayerOnPlay,
                )
            } else {
                OnboardingScreen(onFinished = appViewModel::completeOnboarding)
            }
        }
    }
}
