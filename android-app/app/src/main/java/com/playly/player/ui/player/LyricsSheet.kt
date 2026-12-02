package com.playly.player.ui.player

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.playly.player.R
import com.playly.player.data.lyrics.LrcParser
import com.playly.player.data.lyrics.LyricLine
import com.playly.player.data.lyrics.Lyrics
import com.playly.player.data.lyrics.LyricsOrigin
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.EmptyState
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.StateAction
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylySheet
import com.playly.player.playback.NowPlaying
import com.playly.player.playback.PlaybackPosition
import kotlinx.coroutines.delay

/**
 * The playing track's text (stage 8.2, spec §13). Synced LRC lines light up in time and the
 * page follows them; a tap on a line plays from it. Scrolling by hand stops the following until
 * "Back to current line". Plain text just scrolls. No text is a calm empty state.
 */
@Composable
internal fun LyricsSheet(
    track: NowPlaying,
    lyrics: LyricsUiState,
    position: PlaybackPosition,
    onEdit: () -> Unit,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit,
    onFullScreen: () -> Unit = {},
) {
    // A result for the previous track is still "loading" for this one.
    val ready = (lyrics as? LyricsUiState.Ready)?.takeIf { it.trackId == track.trackId }
    val found = ready?.found
    PlaylySheet(onDismiss = onDismiss) { _ ->
        Column(Modifier.fillMaxWidth().fillMaxHeight(SHEET_HEIGHT)) {
            LyricsHeader(
                track, found?.origin, synced = found?.lyrics is Lyrics.Synced, onEdit = onEdit.takeIf { ready != null },
                onFullScreen = onFullScreen.takeIf { found != null },
            )
            // A new track starts at the top of its own text.
            key(track.trackId) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (val text = found?.lyrics) {
                        is Lyrics.Synced -> SyncedLyrics(text.lines, position, onSeek)
                        is Lyrics.Plain -> PlainLyrics(text.lines)
                        null -> if (ready != null) {
                            EmptyState(
                                icon = R.drawable.ic_lyrics,
                                title = stringResource(R.string.lyrics_empty_title),
                                message = stringResource(R.string.lyrics_empty_message),
                                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                                primaryAction = StateAction(stringResource(R.string.lyrics_create), onEdit, R.drawable.ic_edit),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsHeader(track: NowPlaying, origin: LyricsOrigin?, synced: Boolean, onEdit: (() -> Unit)?, onFullScreen: (() -> Unit)?) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    Row(Modifier.fillMaxWidth().padding(end = spacing.xs), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(start = spacing.page, end = spacing.xs, top = spacing.sm, bottom = spacing.sm)) {
        Text(
            stringResource(R.string.lyrics_title),
            style = PlaylyTheme.typography.sectionTitle,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        val subtitle = listOfNotNull(track.title, track.artist).filter { it.isNotBlank() }.joinToString(" · ")
        Text(subtitle, style = PlaylyTheme.typography.subtitle, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (origin != null) {
            val where = stringResource(
                when (origin) {
                    LyricsOrigin.File -> R.string.lyrics_origin_file
                    LyricsOrigin.Tag -> R.string.lyrics_origin_tag
                    LyricsOrigin.Edited -> R.string.lyrics_origin_edited
                },
            )
            val hint = if (synced) where else stringResource(R.string.lyrics_unsynced, where)
            Text(hint, style = PlaylyTheme.typography.caption, color = colors.textFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (onFullScreen != null) PlaylyIconButton(R.drawable.ic_maximize, stringResource(R.string.lyrics_full_screen), onFullScreen)
    if (onEdit != null) PlaylyIconButton(R.drawable.ic_edit, stringResource(R.string.lyrics_edit), onEdit)
    }
}

/**
 * The line playing now, -1 before the first. Wakes up only when the next line is due (track
 * time runs at the playback speed), not on a timer, and only while the screen is visible.
 */
@Composable
internal fun rememberActiveLine(lines: List<LyricLine>, position: PlaybackPosition): Int {
    fun current(): Int = LrcParser.activeLine(lines, position.at(SystemClock.elapsedRealtime()) + LrcParser.LEAD_MS)
    var active by remember(lines) { mutableIntStateOf(current()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lines, position, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = position.at(SystemClock.elapsedRealtime()) + LrcParser.LEAD_MS
                active = LrcParser.activeLine(lines, now)
                if (!position.advancing) break
                val wait = LrcParser.msUntilNext(lines, now) ?: break
                delay((wait / position.speed.coerceAtLeast(MIN_SPEED)).toLong() + 1)
            }
        }
    }
    return active
}

@Composable
internal fun SyncedLyrics(lines: List<LyricLine>, position: PlaybackPosition, onSeek: (Long) -> Unit, large: Boolean = false) {
    val reduced = PlaylyTheme.motion.reduced
    val active = rememberActiveLine(lines, position)
    val listState = rememberLazyListState()
    val scrollSpec = PlaylyTheme.motion.expand<Float>()
    var following by remember { mutableStateOf(true) }
    var dragging by remember { mutableStateOf(false) }
    // A finger on the text means the reader looks around: stop following until asked.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            when (it) {
                is DragInteraction.Start -> {
                    dragging = true
                    following = false
                }
                is DragInteraction.Stop, is DragInteraction.Cancel -> dragging = false
            }
        }
    }
    // Keyed on the line, not on layout: one scroll per new line. The top padding puts a
    // scrolled-to line at the reading height; near the end the target is clamped to what the
    // list can still move, and nothing runs when it is already there or pinned at the end.
    LaunchedEffect(active, following) {
        if (!LyricsScrollRules.shouldFollow(following, dragging)) return@LaunchedEffect
        val index = active.coerceAtLeast(0)
        val info = listState.layoutInfo
        val visible = info.visibleItemsInfo.firstOrNull { it.index == index }
        if (visible == null) {
            // A far line jumps (no long fling through the text); the list clamps at its ends.
            if (reduced) listState.scrollToItem(index) else listState.animateScrollToItem(index)
            return@LaunchedEffect
        }
        val last = info.visibleItemsInfo.lastOrNull()
        val delta = LyricsScrollRules.followDelta(
            lineOffset = visible.offset,
            roomBack = LyricsScrollRules.roomBack(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset),
            roomForward = LyricsScrollRules.roomForward(
                itemCount = info.totalItemsCount,
                lastVisibleIndex = last?.index ?: -1,
                lastVisibleEnd = last?.let { it.offset + it.size } ?: 0,
                afterContentPadding = info.afterContentPadding,
                viewportEndOffset = info.viewportEndOffset,
            ),
        )
        if (delta == 0) return@LaunchedEffect
        // A visible line glides with the theme's curve.
        if (reduced) listState.scrollBy(delta.toFloat()) else listState.animateScrollBy(delta.toFloat(), scrollSpec)
    }
    val seekLabel = stringResource(R.string.lyrics_seek_line)
    val nowLabel = stringResource(R.string.lyrics_line_now)
    val gapLabel = stringResource(R.string.lyrics_instrumental)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = maxHeight * FOCUS_FRACTION, bottom = maxHeight * (1 - FOCUS_FRACTION) + nav),
            modifier = Modifier.fillMaxSize().nestedScroll(HoldAtEnd),
        ) {
            itemsIndexed(lines, key = { i, _ -> i }) { i, line ->
                SyncedLine(
                    text = line.text,
                    phase = when {
                        i == active -> LinePhase.Now
                        i < active -> LinePhase.Past
                        else -> LinePhase.Next
                    },
                    labels = LineLabels(seekLabel, nowLabel, gapLabel),
                    style = if (large) SyncedLargeStyle else SyncedStyle,
                    onClick = {
                        following = true
                        onSeek(line.timeMs)
                    },
                )
            }
        }
        AnimatedVisibility(
            visible = !following,
            enter = fadeIn(PlaylyTheme.motion.standard()),
            exit = fadeOut(PlaylyTheme.motion.exit()),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = PlaylyTheme.spacing.md),
        ) {
            PlaylyButton(
                stringResource(R.string.lyrics_follow),
                onClick = { following = true },
                style = PlaylyButtonStyle.Primary,
            )
        }
    }
}

/**
 * Pinned at the end of the text, a further push up stops at the list: it reaches neither the
 * sheet behind (already at its top) nor an end stretch, which fought each other and shook the
 * page. A pull down at the top still goes on to the sheet's swipe-to-close.
 */
private object HoldAtEnd : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        Offset(0f, LyricsScrollRules.keepAtEnd(available.y))

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        Velocity(0f, LyricsScrollRules.keepAtEnd(available.y))
}

private enum class LinePhase { Past, Now, Next }

private class LineLabels(val seek: String, val now: String, val gap: String)

@Composable
private fun SyncedLine(text: String, phase: LinePhase, labels: LineLabels, style: androidx.compose.ui.text.TextStyle, onClick: () -> Unit) {
    val colors = PlaylyTheme.colors
    // Only the colour changes, so lines never reflow while the song plays.
    val color by animateColorAsState(
        targetValue = when (phase) {
            LinePhase.Now -> colors.textPrimary
            LinePhase.Past -> colors.textMuted
            LinePhase.Next -> colors.textSecondary.copy(alpha = NEXT_ALPHA)
        },
        animationSpec = PlaylyTheme.motion.tint(),
        label = "lyricLine",
    )
    // The current line grows a little; scale is drawn, not laid out, so nothing reflows.
    val scale by animateFloatAsState(
        targetValue = if (phase == LinePhase.Now) 1f else IDLE_SCALE,
        animationSpec = PlaylyTheme.motion.standard(),
        label = "lyricScale",
    )
    val originX = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else 0f
    Text(
        text.ifEmpty { GAP_MARK },
        style = style,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(originX, 0.5f)
            }
            .clip(PlaylyTheme.shapes.medium)
            .clickable(onClickLabel = labels.seek, onClick = onClick)
            .semantics {
                if (text.isEmpty()) contentDescription = labels.gap
                if (phase == LinePhase.Now) stateDescription = labels.now
            }
            .padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xs),
    )
}

@Composable
internal fun PlainLyrics(lines: List<String>, large: Boolean = false) {
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        contentPadding = PaddingValues(
            start = PlaylyTheme.spacing.page,
            end = PlaylyTheme.spacing.page,
            top = PlaylyTheme.spacing.sm,
            bottom = PlaylyTheme.spacing.xl + nav,
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(lines, key = { i, _ -> i }) { _, line ->
            // Blank lines split verses.
            if (line.isEmpty()) {
                Spacer(Modifier.height(PlaylyTheme.spacing.md))
            } else {
                Text(line, style = if (large) PlainLargeStyle else PlainStyle, color = if (large) PlaylyTheme.colors.textPrimary else PlaylyTheme.colors.textSecondary)
            }
        }
    }
}

private val SyncedStyle = androidx.compose.ui.text.TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
private val SyncedLargeStyle = androidx.compose.ui.text.TextStyle(fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
private val PlainLargeStyle = androidx.compose.ui.text.TextStyle(fontSize = 22.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium)
private val PlainStyle = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium)

private const val SHEET_HEIGHT = 0.9f
/** How far down the page the current line sits. */
private const val FOCUS_FRACTION = 0.3f
private const val NEXT_ALPHA = 0.75f
private const val IDLE_SCALE = 0.94f
private const val MIN_SPEED = 0.1f
private const val GAP_MARK = "♪"
