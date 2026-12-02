package com.playly.player.ui.screens.backdrop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.playly.player.R
import com.playly.player.data.settings.BackdropKind
import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.data.settings.WallpaperStore
import com.playly.player.designsystem.LocalPlaylyColors
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.ConfirmDialog
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyChip
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylyTopBar
import com.playly.player.designsystem.withSurfaceOpacity
import com.playly.player.ui.CollectMessages
import com.playly.player.ui.backdrop.BackdropLayers
import com.playly.player.ui.backdrop.rememberCoverBitmap
import com.playly.player.ui.backdrop.rememberWallpaperBitmap
import com.playly.player.ui.rememberOpenDocument

/**
 * Settings → Appearance → Background (2.1 stage 7): the real background with a mock of the
 * interface over it, full screen; the controls sit in a panel under it (beside it in landscape).
 * A finger drag moves the picture, a pinch zooms it; sliders and TalkBack actions do the same.
 */
@Composable
fun BackdropEditorScreen(onBack: () -> Unit, viewModel: BackdropEditorViewModel = viewModel(factory = BackdropEditorViewModel.Factory)) {
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val artwork by viewModel.artwork.collectAsStateWithLifecycle()
    CollectMessages(viewModel.messages)
    androidx.compose.runtime.LaunchedEffect(closed) { if (closed) onBack() }

    val dirty = BackdropDraftRules.isDirty(saved, draft)
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val leave = { if (dirty) confirmLeave = true else onBack() }
    BackHandler(enabled = dirty && !closed) { confirmLeave = true }

    val current = draft
    if (current == null) {
        Box(Modifier.fillMaxSize().background(PlaylyTheme.colors.background))
        return
    }
    val context = LocalContext.current
    val file = remember(current.file) { WallpaperStore.fileIn(context, current.file) }
    val style = current.style
    val picture = when (style.kind) {
        BackdropKind.Image -> rememberWallpaperBitmap(file)
        BackdropKind.Cover -> rememberCoverBitmap(artwork)
        else -> null
    }
    val openImage = rememberOpenDocument(arrayOf("image/*")) { viewModel.importImage(it) }
    val openParticles = com.playly.player.ui.rememberOpenDocuments(arrayOf("image/*")) { viewModel.importParticles(it) }
    val particleActions = remember(viewModel, openParticles) { ParticleActions(openParticles, viewModel::removeParticle, viewModel::clearParticles) }
    var panelOpen by rememberSaveable { mutableStateOf(true) }
    val shown = BackdropRules.visible(style, file != null)

    var boxOrigin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { boxOrigin = it.positionInRoot() }) {
        val boxW = constraints.maxWidth.toFloat()
        val boxH = constraints.maxHeight.toFloat()
        val wide = maxWidth > maxHeight && maxWidth >= WIDE
        val panelWidth = maxWidth * PANEL_SHARE
        val panelMaxHeight = maxHeight * PANEL_SHARE_TALL
        BackdropLayers(if (shown) style else style.copy(kind = BackdropKind.None), picture, Modifier.fillMaxSize())
        val movable = style.kind == BackdropKind.Image && picture != null
        val controls: @Composable () -> Unit = {
            BackdropControls(
                draft = current,
                hasPicture = picture != null,
                onEdit = viewModel::edit,
                onKind = viewModel::setKind,
                onPickImage = openImage,
                onRemoveImage = viewModel::removeImage,
                particleActions = particleActions,
            )
        }
        val preview: @Composable (Modifier) -> Unit = { m ->
            PreviewArea(
                modifier = m,
                uiOpacity = if (shown) style.uiOpacity else 1f,
                picture = if (movable) picture else null,
                onPan = { dx, dy, pic -> viewModel.edit { BackdropRules.pan(it, dx, dy, pic.width.toFloat(), pic.height.toFloat(), boxW, boxH) } },
                onZoom = { f, at, pic ->
                    viewModel.edit {
                        if (at == null || pic == null) BackdropRules.zoom(it, f)
                        else BackdropRules.zoomAt(it, f, at.x - boxOrigin.x, at.y - boxOrigin.y, pic.width.toFloat(), pic.height.toFloat(), boxW, boxH)
                    }
                },
                onNudge = { dx, dy -> viewModel.edit { BackdropRules.nudge(it, dx, dy) } },
                onCenter = { viewModel.edit { it.copy(offsetX = 0f, offsetY = 0f, scale = 1f) } },
            )
        }
        val panel: @Composable (Modifier, Boolean) -> Unit = { m, collapsible ->
            ControlsPanel(
                modifier = m,
                open = panelOpen || !collapsible,
                collapsible = collapsible,
                onToggle = { panelOpen = !panelOpen },
                dirty = dirty,
                onReset = viewModel::resetEffects,
                onSave = viewModel::save,
                resetEnabled = style.kind != BackdropKind.None,
                content = controls,
            )
        }
        val title = stringResource(R.string.backdrop_title)
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    PlaylyTopBar(title = title, onBack = leave)
                    preview(Modifier.weight(1f).fillMaxWidth())
                }
                panel(Modifier.width(panelWidth).fillMaxHeight(), false)
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                PlaylyTopBar(title = title, onBack = leave)
                preview(Modifier.weight(1f).fillMaxWidth())
                panel(Modifier.fillMaxWidth().heightIn(max = panelMaxHeight), true)
            }
        }
    }

    if (confirmLeave) {
        ConfirmDialog(
            title = stringResource(R.string.backdrop_discard_title),
            message = stringResource(R.string.backdrop_discard_message),
            confirmLabel = stringResource(R.string.lyrics_discard),
            onConfirm = {
                confirmLeave = false
                onBack()
            },
            onDismiss = { confirmLeave = false },
            dangerous = true,
        )
    }
}

/** The mock interface over the background; also the drag / pinch surface, with TalkBack actions. */
@Composable
private fun PreviewArea(
    modifier: Modifier,
    uiOpacity: Float,
    picture: ImageBitmap?,
    onPan: (Float, Float, ImageBitmap) -> Unit,
    /** Factor, the point between the fingers in root coordinates (null = the middle) and the picture. */
    onZoom: (Float, Offset?, ImageBitmap?) -> Unit,
    onNudge: (Float, Float) -> Unit,
    onCenter: () -> Unit,
) {
    val base = PlaylyTheme.colors
    // Only the draft's opacity: the theme around already carries the saved one, which must not stack.
    val previewColors = remember(base, uiOpacity) { base.withSurfaceOpacity(uiOpacity) }
    val description = stringResource(if (picture != null) R.string.backdrop_preview else R.string.backdrop_preview_plain)
    val labels = listOf(
        stringResource(R.string.backdrop_move_left), stringResource(R.string.backdrop_move_right),
        stringResource(R.string.backdrop_move_up), stringResource(R.string.backdrop_move_down),
        stringResource(R.string.backdrop_zoom_in), stringResource(R.string.backdrop_zoom_out),
        stringResource(R.string.backdrop_center),
    )
    val step = BackdropRules.OFFSET_STEP
    // The gesture loop outlives recompositions (rotation, a new size): it reads the latest handlers.
    val latestPan by rememberUpdatedState(onPan)
    val latestZoom by rememberUpdatedState(onZoom)
    // Where this area sits in the root: the picture is laid out over the whole screen, not just here.
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .onGloballyPositioned { origin = it.positionInRoot() }
            .clipToBounds()
            .then(
                if (picture != null) {
                    Modifier.pointerInput(picture) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            latestPan(pan.x, pan.y, picture)
                            if (zoom != 1f) latestZoom(zoom, centroid + origin, picture)
                        }
                    }
                } else {
                    Modifier
                },
            )
            .semantics {
                contentDescription = description
                if (picture != null) {
                    customActions = listOf(
                        CustomAccessibilityAction(labels[0]) { onNudge(-step, 0f); true },
                        CustomAccessibilityAction(labels[1]) { onNudge(step, 0f); true },
                        CustomAccessibilityAction(labels[2]) { onNudge(0f, -step); true },
                        CustomAccessibilityAction(labels[3]) { onNudge(0f, step); true },
                        CustomAccessibilityAction(labels[4]) { onZoom(1f + BackdropRules.SCALE_STEP, null, null); true },
                        CustomAccessibilityAction(labels[5]) { onZoom(1f / (1f + BackdropRules.SCALE_STEP), null, null); true },
                        CustomAccessibilityAction(labels[6]) { onCenter(); true },
                    )
                }
            },
    ) {
        CompositionLocalProvider(LocalPlaylyColors provides previewColors) { MockInterface(Modifier.fillMaxSize()) }
    }
}

@Composable
private fun ControlsPanel(
    modifier: Modifier,
    open: Boolean,
    collapsible: Boolean,
    onToggle: () -> Unit,
    dirty: Boolean,
    onReset: () -> Unit,
    onSave: () -> Unit,
    resetEnabled: Boolean,
    content: @Composable () -> Unit,
) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val spacing = PlaylyTheme.spacing
    val shape = if (collapsible) RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp) else RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)
    Column(
        modifier
            .clip(shape)
            .background(colors.surfaceOverlay)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        if (collapsible) {
            val turn by animateFloatAsState(if (open) 0f else 180f, motion.standard(), label = "backdropPanelChevron")
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PlaylyIconButton(
                    icon = R.drawable.ic_expand_more,
                    contentDescription = stringResource(if (open) R.string.backdrop_panel_hide else R.string.backdrop_panel_show),
                    onClick = onToggle,
                    tint = colors.textSecondary,
                    modifier = Modifier.graphicsLayer { rotationZ = turn },
                )
            }
        } else {
            Box(Modifier.padding(top = spacing.md))
        }
        AnimatedVisibility(
            visible = open,
            modifier = Modifier.weight(1f, fill = false),
            enter = expandVertically(motion.standard()) + fadeIn(motion.enter()),
            exit = shrinkVertically(motion.standard()) + fadeOut(motion.exit()),
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = spacing.page),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) { content() }
        }
        ActionsRow(dirty, onReset, onSave, resetEnabled)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionsRow(dirty: Boolean, onReset: () -> Unit, onSave: () -> Unit, resetEnabled: Boolean) {
    val spacing = PlaylyTheme.spacing
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = spacing.page, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        PlaylyButton(
            text = stringResource(R.string.backdrop_reset_effects),
            onClick = onReset,
            style = PlaylyButtonStyle.Secondary,
            enabled = resetEnabled,
        )
        PlaylyButton(text = stringResource(R.string.action_save), onClick = onSave, enabled = dirty)
    }
}

/** A few rows and a mini-player in Playly style; panels use the draft's panel opacity. */
@Composable
private fun MockInterface(modifier: Modifier) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    Box(modifier.padding(horizontal = spacing.page, vertical = spacing.sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text(stringResource(R.string.backdrop_mock_section), style = PlaylyTheme.typography.sectionTitle, color = colors.textPrimary)
            Column(Modifier.fillMaxWidth().clip(PlaylyTheme.shapes.card).background(colors.surface)) {
                repeat(MOCK_ROWS) { MockRow(Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs)) }
            }
        }
        MockMiniPlayer(Modifier.align(Alignment.BottomCenter))
    }
}

private val WIDE = 560.dp
private const val PANEL_SHARE = 0.45f
private const val PANEL_SHARE_TALL = 0.55f
private const val MOCK_ROWS = 3

