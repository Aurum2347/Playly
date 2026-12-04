package com.playly.player.ui.player

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.core.formatClock
import com.playly.player.data.lyrics.DraftLine
import com.playly.player.data.lyrics.LyricsDraft
import com.playly.player.data.lyrics.LyricsOrigin
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.KeepLtr
import com.playly.player.designsystem.components.ConfirmDialog
import com.playly.player.designsystem.components.LoadingState
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyChip
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylyPlayButton
import com.playly.player.designsystem.components.PlaylySeekBar
import com.playly.player.playback.NowPlaying
import com.playly.player.playback.PlaybackPosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What the lyrics editor can do with playback and storage. */
internal class LyricsEditorActions(
    val onTogglePlay: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onSave: suspend (trackId: Long, text: String) -> Unit,
    val onRevert: suspend (trackId: Long) -> Unit,
)

private enum class EditorMode { Timing, Text }

/**
 * Full-screen lyrics editor over the player (desktop parity). "Метки времени": play the song
 * and tap "Отметить строку" as the highlighted line starts; the highlight moves on. "Текст":
 * paste or fix the words. Saved as Playly's own copy; the music folder is never written.
 */
@Composable
internal fun LyricsEditor(
    track: NowPlaying,
    lyrics: LyricsUiState,
    position: PlaybackPosition,
    playing: Boolean,
    actions: LyricsEditorActions,
    onClose: () -> Unit,
) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    // The track the editor was opened for; the queue may move on while editing.
    val editedId = rememberSaveable { track.trackId }
    val ready = (lyrics as? LyricsUiState.Ready)?.takeIf { it.trackId == editedId }
    var original by rememberSaveable { mutableStateOf<String?>(null) }
    var raw by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf<EditorMode?>(null) }
    var cursor by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(ready) {
        if (ready == null || original != null) return@LaunchedEffect
        val text = LyricsDraft.text(LyricsDraft.from(ready.found?.lyrics))
        original = text
        raw = text
        // Nothing to stamp yet: start where the words go in.
        mode = if (text.isBlank()) EditorMode.Text else EditorMode.Timing
        cursor = LyricsDraft.from(ready.found?.lyrics).indexOfFirst { it.timeMs == null && it.text.isNotEmpty() }.coerceAtLeast(0)
    }
    val lines = remember(raw) { LyricsDraft.parse(raw) }
    val undo = remember { mutableStateListOf<Pair<String, Int>>() }
    val dirty = original != null && raw != original
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmRevert by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val close = { if (dirty) confirmDiscard = true else onClose() }
    BackHandler(onBack = close)
    val pane = stringResource(R.string.lyrics_editor_title)

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .semantics { paneTitle = pane }
            // Over the player: touches stop here instead of reaching its swipe-to-close.
            .pointerInput(Unit) { detectTapGestures { } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
    ) {
        EditorTopBar(
            title = track.title.takeIf { track.trackId == editedId },
            canSave = dirty && lines.isNotEmpty() && !busy,
            canRevert = ready?.found?.origin == LyricsOrigin.Edited && !busy,
            onClose = close,
            onRevert = { confirmRevert = true },
            onSave = {
                busy = true
                failed = false
                scope.launch {
                    try {
                        actions.onSave(editedId, LyricsDraft.lrc(lines))
                        onClose()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        busy = false
                    }
                }
            },
        )
        if (failed) {
            Text(
                stringResource(R.string.lyrics_save_failed),
                style = PlaylyTheme.typography.subtitle,
                color = colors.danger,
                modifier = Modifier.padding(horizontal = spacing.page, vertical = spacing.xxs),
            )
        }
        val current = mode
        if (ready == null || current == null) {
            LoadingState(stringResource(R.string.state_loading_library), Modifier.weight(1f))
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = spacing.page),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            PlaylyChip(stringResource(R.string.lyrics_mode_timing), current == EditorMode.Timing, onClick = { mode = EditorMode.Timing })
            PlaylyChip(stringResource(R.string.lyrics_mode_text), current == EditorMode.Text, onClick = { mode = EditorMode.Text })
        }
        when (current) {
            EditorMode.Text -> RawEditor(raw, onChange = { raw = it }, modifier = Modifier.weight(1f))
            EditorMode.Timing -> {
                val sameTrack = track.trackId == editedId
                TimingList(
                    lines = lines,
                    cursor = cursor.coerceIn(0, (lines.size - 1).coerceAtLeast(0)),
                    onCursor = { cursor = it },
                    onSeekTo = { ms -> if (sameTrack) actions.onSeek(ms) },
                    onClear = { i ->
                        undo += raw to cursor
                        raw = LyricsDraft.text(LyricsDraft.clearAt(lines, i))
                    },
                    modifier = Modifier.weight(1f),
                )
                TimingPanel(
                    position = position,
                    playing = playing,
                    sameTrack = sameTrack,
                    unstamped = LyricsDraft.unstamped(lines),
                    total = lines.count { it.text.isNotEmpty() },
                    canStamp = lines.isNotEmpty() && sameTrack,
                    canUndo = undo.isNotEmpty(),
                    actions = actions,
                    onStamp = {
                        undo += raw to cursor
                        val at = position.at(SystemClock.elapsedRealtime())
                        val (stamped, next) = LyricsDraft.stampAt(lines, cursor.coerceIn(0, lines.lastIndex), at)
                        raw = LyricsDraft.text(stamped)
                        cursor = next
                    },
                    onUndo = {
                        val (previous, at) = undo.removeAt(undo.lastIndex)
                        raw = previous
                        cursor = at
                    },
                )
            }
        }
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = stringResource(R.string.lyrics_discard_title),
            message = stringResource(R.string.lyrics_discard_message),
            confirmLabel = stringResource(R.string.lyrics_discard),
            onConfirm = {
                confirmDiscard = false
                onClose()
            },
            onDismiss = { confirmDiscard = false },
            dangerous = true,
        )
    }
    if (confirmRevert) {
        ConfirmDialog(
            title = stringResource(R.string.lyrics_revert),
            message = stringResource(R.string.lyrics_revert_message),
            confirmLabel = stringResource(R.string.lyrics_revert_confirm),
            onConfirm = {
                confirmRevert = false
                busy = true
                scope.launch {
                    try {
                        actions.onRevert(editedId)
                        onClose()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        busy = false
                    }
                }
            },
            onDismiss = { confirmRevert = false },
        )
    }
}

@Composable
private fun EditorTopBar(
    title: String?,
    canSave: Boolean,
    canRevert: Boolean,
    onClose: () -> Unit,
    onRevert: () -> Unit,
    onSave: () -> Unit,
) {
    val spacing = PlaylyTheme.spacing
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = spacing.xxs, end = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylyIconButton(R.drawable.ic_close, stringResource(R.string.lyrics_close), onClose)
        Spacer(Modifier.width(spacing.xxs))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.lyrics_editor_title),
                style = PlaylyTheme.typography.sectionTitle,
                color = PlaylyTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (title != null) {
                Text(title, style = PlaylyTheme.typography.subtitle, color = PlaylyTheme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (canRevert) PlaylyIconButton(R.drawable.ic_restore, stringResource(R.string.lyrics_revert), onRevert)
        PlaylyButton(stringResource(R.string.lyrics_save), onClick = onSave, enabled = canSave)
    }
}

@Composable
private fun RawEditor(raw: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    // Local field state keeps the cursor; the draft follows every change.
    var field by remember { mutableStateOf(TextFieldValue(raw, TextRange(raw.length))) }
    if (field.text != raw) field = TextFieldValue(raw, TextRange(raw.length))
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.page, vertical = spacing.sm)
            .clip(PlaylyTheme.shapes.medium)
            .background(colors.surface)
            .padding(spacing.md),
    ) {
        if (raw.isEmpty()) {
            Text(stringResource(R.string.lyrics_text_hint), style = PlaylyTheme.typography.body, color = colors.textFaint)
        }
        BasicTextField(
            value = field,
            onValueChange = {
                field = it
                onChange(it.text)
            },
            textStyle = PlaylyTheme.typography.body.copy(color = colors.textPrimary, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimingList(
    lines: List<DraftLine>,
    cursor: Int,
    onCursor: (Int) -> Unit,
    onSeekTo: (Long) -> Unit,
    onClear: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    if (lines.isEmpty()) {
        Box(modifier.fillMaxWidth().padding(spacing.page), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.lyrics_timing_empty), style = PlaylyTheme.typography.body, color = colors.textMuted)
        }
        return
    }
    val listState = rememberLazyListState()
    // Keep the highlighted line in view, a couple of lines below the top.
    LaunchedEffect(cursor) {
        val visible = listState.layoutInfo.visibleItemsInfo
        val shown = visible.any { it.index == cursor } && visible.lastOrNull()?.index != cursor
        if (!shown) listState.animateScrollToItem((cursor - 2).coerceAtLeast(0))
    }
    val haptics = LocalHapticFeedback.current
    val gap = stringResource(R.string.lyrics_instrumental)
    val unstampLabel = stringResource(R.string.lyrics_unstamp)
    val seekLabel = stringResource(R.string.lyrics_seek_to_stamp)
    LazyColumn(state = listState, modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = spacing.xs)) {
        itemsIndexed(lines, key = { i, _ -> i }) { i, line ->
            val selected = i == cursor
            val fill by animateColorAsState(if (selected) colors.selected else Color.Transparent, PlaylyTheme.motion.tint(), label = "lineFill")
            val time = line.timeMs
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.xs)
                    .clip(PlaylyTheme.shapes.medium)
                    .background(fill)
                    .combinedClickable(
                        onClick = { onCursor(i) },
                        onLongClick = if (time != null) { { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onClear(i) } } else null,
                        onLongClickLabel = unstampLabel,
                    )
                    .semantics {
                        this.selected = selected
                        if (time != null) {
                            customActions = listOf(
                                CustomAccessibilityAction(seekLabel) { onSeekTo(time); true },
                                CustomAccessibilityAction(unstampLabel) { onClear(i); true },
                            )
                        }
                    }
                    .heightIn(min = PlaylyTheme.spacing.minTouch)
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    time?.let(LyricsDraft::label) ?: "—",
                    style = PlaylyTheme.typography.caption.copy(fontFamily = FontFamily.Monospace),
                    color = if (time != null) colors.textSecondary else colors.textFaint,
                    maxLines = 1,
                    modifier = Modifier
                        .widthIn(min = 64.dp)
                        .clip(PlaylyTheme.shapes.small)
                        .then(if (time != null) Modifier.combinedClickable(onClickLabel = seekLabel, onClick = { onSeekTo(time) }) else Modifier)
                        .padding(vertical = spacing.xxs),
                )
                Spacer(Modifier.width(spacing.sm))
                Text(
                    line.text.ifEmpty { "♪ $gap" },
                    style = if (selected) PlaylyTheme.typography.title else PlaylyTheme.typography.body,
                    color = when {
                        selected -> colors.textPrimary
                        line.text.isEmpty() -> colors.textFaint
                        else -> colors.textSecondary
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TimingPanel(
    position: PlaybackPosition,
    playing: Boolean,
    sameTrack: Boolean,
    unstamped: Int,
    total: Int,
    canStamp: Boolean,
    canUndo: Boolean,
    actions: LyricsEditorActions,
    onStamp: () -> Unit,
    onUndo: () -> Unit,
) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    val live = rememberLiveClock(position)
    val duration = position.durationMs
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = spacing.page, vertical = spacing.sm),
    ) {
        Text(
            when {
                !sameTrack -> stringResource(R.string.lyrics_track_changed)
                unstamped == 0 && total > 0 -> stringResource(R.string.lyrics_all_stamped)
                unstamped in 1 until total -> pluralStringResource(R.plurals.lyrics_unstamped, unstamped, unstamped)
                else -> stringResource(R.string.lyrics_timing_hint)
            },
            style = PlaylyTheme.typography.caption,
            color = if (!sameTrack) colors.danger else colors.textMuted,
        )
        if (sameTrack) {
            Spacer(Modifier.heightIn(min = spacing.xs))
            val shownText = formatClock(live.value / 1000 * 1000)
            val durationText = if (duration > 0) formatClock(duration) else "--:--"
            // RTL: the timeline and its transport stay left to right, as in the player.
            KeepLtr {
            Column {
                PlaylySeekBar(
                    fraction = { if (duration > 0) live.value.toFloat() / duration else 0f },
                    onScrub = {},
                    onSeek = { f -> actions.onSeek((f * duration).toLong()) },
                    contentDescription = stringResource(R.string.player_seek),
                    stateDescription = stringResource(R.string.player_position_of, shownText, durationText),
                    enabled = duration > 0,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$shownText / $durationText", style = PlaylyTheme.typography.caption, color = colors.textMuted, modifier = Modifier.weight(1f))
                    PlaylyButton(
                        stringResource(R.string.lyrics_back),
                        onClick = { actions.onSeek((live.value - SKIP_MS).coerceAtLeast(0)) },
                        style = PlaylyButtonStyle.Text,
                    )
                    PlaylyPlayButton(
                        showPlay = !playing,
                        onClick = actions.onTogglePlay,
                        size = 48.dp,
                        contentDescription = stringResource(if (playing) R.string.player_pause else R.string.player_play),
                    )
                    PlaylyButton(
                        stringResource(R.string.lyrics_forward),
                        onClick = { actions.onSeek((live.value + SKIP_MS).coerceAtMost(duration.coerceAtLeast(0))) },
                        style = PlaylyButtonStyle.Text,
                    )
                }
            }
            }
        }
        Spacer(Modifier.heightIn(min = spacing.xs))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlaylyIconButton(R.drawable.ic_undo, stringResource(R.string.lyrics_undo), onUndo, enabled = canUndo)
            Spacer(Modifier.width(spacing.xs))
            PlaylyButton(
                stringResource(R.string.lyrics_stamp),
                onClick = onStamp,
                enabled = canStamp,
                icon = R.drawable.ic_timer,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private const val SKIP_MS = 3_000L
