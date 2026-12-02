package com.playly.player.ui.player

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.playly.player.R
import com.playly.player.data.artwork.TrackCovers
import com.playly.player.data.lyrics.Lyrics
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.playback.NowPlaying
import com.playly.player.playback.PlaybackPosition

/**
 * Full-screen lyrics (stage 8 batch C): large text over the blurred cover (Android 12+; older
 * versions get a dimmed wash of the cover colour). Synced lyrics follow the song and a tapped
 * line seeks there; plain lyrics just scroll. The screen stays on while it is open.
 */
@Composable
internal fun LyricsFullScreen(
    track: NowPlaying,
    lyrics: LyricsUiState,
    position: PlaybackPosition,
    tint: Color?,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    BackHandler(onBack = onClose)
    val view = LocalView.current
    DisposableEffect(view) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before }
    }
    val pane = stringResource(R.string.lyrics_title)
    val ready = (lyrics as? LyricsUiState.Ready)?.takeIf { it.trackId == track.trackId }
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .semantics { paneTitle = pane }
            // Over the player: touches stop here instead of reaching its swipe-to-close.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        LyricsBackground(track, tint)
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(
                Modifier.fillMaxWidth().padding(start = spacing.xs, end = spacing.page, top = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaylyIconButton(R.drawable.ic_close, stringResource(R.string.lyrics_full_screen_close), onClose)
                Column(Modifier.weight(1f).padding(start = spacing.xs)) {
                    Text(
                        track.title,
                        style = PlaylyTheme.typography.sectionTitle,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    track.artist?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = PlaylyTheme.typography.subtitle, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            // Wide screens (landscape, tablets) keep a readable line length.
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                key(track.trackId) {
                    Box(Modifier.widthIn(max = MAX_TEXT_WIDTH).fillMaxSize()) {
                        when (val text = ready?.found?.lyrics) {
                            is Lyrics.Synced -> SyncedLyrics(text.lines, position, onSeek, large = true)
                            is Lyrics.Plain -> PlainLyrics(text.lines, large = true)
                            null -> if (ready != null) {
                                Text(
                                    stringResource(R.string.lyrics_empty_title),
                                    style = PlaylyTheme.typography.subtitle,
                                    color = colors.textMuted,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The cover, blurred and dimmed under the theme background so text keeps its contrast. */
@Composable
private fun LyricsBackground(track: NowPlaying, tint: Color?) {
    val colors = PlaylyTheme.colors
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        Crossfade(targetState = track.artwork, animationSpec = PlaylyTheme.motion.fade(FADE_MS), label = "lyricsBackdrop") { artwork ->
            if (artwork != null) {
                val custom = TrackCovers.pathFor(artwork.uri)
                val request = remember(artwork, custom) { ImageRequest.Builder(context).data(artwork).size(BACKDROP_PX).build() }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = ZOOM
                            scaleY = ZOOM
                        }
                        .blur(BLUR, BlurredEdgeTreatment.Rectangle),
                )
            }
        }
        Box(Modifier.fillMaxSize().background(colors.background.copy(alpha = SCRIM_ALPHA)))
    } else {
        val wash = tint?.let { lerp(colors.background, it, TINT_STRENGTH) } ?: colors.background
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to wash, 1f to colors.background)))
    }
}

private val MAX_TEXT_WIDTH = 720.dp
private val BLUR = 48.dp
private const val BACKDROP_PX = 128
private const val ZOOM = 1.2f
private const val SCRIM_ALPHA = 0.68f
private const val TINT_STRENGTH = 0.35f
private const val FADE_MS = 600
