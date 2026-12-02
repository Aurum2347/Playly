package com.playly.player.ui.screens.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.playly.player.R
import com.playly.player.data.settings.AccentColors
import com.playly.player.data.settings.BackdropKind
import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.ThemeImageStore
import com.playly.player.data.settings.ThemePreset
import com.playly.player.data.settings.ThemePresets
import com.playly.player.designsystem.AngledGradient
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.ConfirmDialog
import com.playly.player.designsystem.components.PlaylyDialog
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylyTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.hypot

/**
 * Stage 8 batch C, redone in 2.1 stage 4: "Themes" under Settings → Appearance. The first tile
 * is the standard look (with a reset sign), then the designed themes and the user's own; the
 * one in use is outlined and ticked. A tap applies a theme; the last tile saves the look in
 * use under a name; a long press (or the TalkBack action) deletes one of the user's own.
 */
@Composable
internal fun ThemesSection(appearance: AppearanceSettingsUi, viewModel: SettingsViewModel) {
    val spacing = PlaylyTheme.spacing
    var naming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val themes = ThemePresets.tiles(appearance.userThemes)
    val active = ThemePresets.active(themes, appearance.look)
    Column(Modifier.fillMaxWidth().padding(vertical = spacing.sm)) {
        Text(
            stringResource(R.string.themes_title),
            style = PlaylyTheme.typography.body,
            color = PlaylyTheme.colors.textPrimary,
            modifier = Modifier.padding(horizontal = spacing.md),
        )
        Text(
            stringResource(R.string.themes_subtitle),
            style = PlaylyTheme.typography.caption,
            color = PlaylyTheme.colors.textMuted,
            modifier = Modifier.padding(horizontal = spacing.md),
        )
        Spacer(Modifier.height(spacing.sm))
        val listState = rememberLazyListState()
        // Bring the active tile into view when the section opens.
        LaunchedEffect(Unit) {
            val index = themes.indexOfFirst { it.id == active?.id }
            if (index > 1) listState.scrollToItem(index - 1)
        }
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            items(themes, key = { it.id }) { theme ->
                ThemeTile(
                    theme = theme,
                    name = themeName(theme),
                    active = theme.id == active?.id,
                    onClick = { viewModel.applyTheme(theme) },
                    onDelete = if (theme.isBuiltIn) null else ({ deleting = theme.id }),
                )
            }
            item(key = "save") { SaveTile(onClick = { naming = true }) }
        }
    }
    if (naming) {
        NameThemeDialog(onSave = { viewModel.saveTheme(it); naming = false }, onDismiss = { naming = false })
    }
    val doomed = deleting?.let { id -> appearance.userThemes.firstOrNull { it.id == id } }
    if (doomed != null) {
        ConfirmDialog(
            title = stringResource(R.string.themes_delete_title),
            message = stringResource(R.string.themes_delete_message, doomed.name),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = { viewModel.deleteTheme(doomed.id); deleting = null },
            onDismiss = { deleting = null },
            dangerous = true,
        )
    }
}

@Composable
private fun themeName(theme: ThemePreset): String = when (theme.id.removePrefix(ThemePreset.BUILT_IN)) {
    "standard" -> stringResource(R.string.theme_standard)
    "midnight" -> stringResource(R.string.theme_midnight)
    "aurora" -> stringResource(R.string.theme_aurora)
    "sunset" -> stringResource(R.string.theme_sunset)
    "ocean" -> stringResource(R.string.theme_ocean)
    "sakura" -> stringResource(R.string.theme_sakura)
    "forest" -> stringResource(R.string.theme_forest)
    "ember" -> stringResource(R.string.theme_ember)
    "lavender" -> stringResource(R.string.theme_lavender)
    "cosmos" -> stringResource(R.string.theme_cosmos)
    "sand" -> stringResource(R.string.theme_sand)
    "graphite" -> stringResource(R.string.theme_graphite)
    else -> theme.name
}

/** Tiles grow a little with a large font so their names keep room. */
@Composable
private fun tileWidth() = TILE_WIDTH * LocalDensity.current.fontScale.coerceIn(1f, 1.35f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThemeTile(theme: ThemePreset, name: String, active: Boolean, onClick: () -> Unit, onDelete: (() -> Unit)?) {
    val colors = PlaylyTheme.colors
    val shape = PlaylyTheme.shapes.medium
    val mark by animateFloatAsState(if (active) 1f else 0f, PlaylyTheme.motion.standard(), label = "themeActive")
    val selectedLabel = stringResource(R.string.themes_selected)
    val deleteLabel = stringResource(R.string.themes_delete_action)
    val description = if (theme.isStandard) "$name. ${stringResource(R.string.themes_standard_hint)}" else name
    Column(
        Modifier
            .width(tileWidth())
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onDelete, onLongClickLabel = onDelete?.let { deleteLabel })
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.RadioButton
                selected = active
                if (active) stateDescription = selectedLabel
                onClick { onClick(); true }
                if (onDelete != null) customActions = listOf(CustomAccessibilityAction(deleteLabel) { onDelete(); true })
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(TILE_HEIGHT)
                .clip(shape)
                .border(1.dp, colors.borderSoft, shape)
                .border(2.dp, colors.textPrimary.copy(alpha = mark), shape),
        ) {
            ThemePreview(theme)
            if (mark > 0f) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(colors.textPrimary.copy(alpha = mark)),
                    contentAlignment = Alignment.Center,
                ) {
                    PlaylyIcon(R.drawable.ic_check, contentDescription = null, tint = colors.background.copy(alpha = mark), size = 12.dp)
                }
            }
        }
        Text(
            name,
            style = PlaylyTheme.typography.caption,
            color = if (active) colors.textPrimary else colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}

/**
 * A small picture of the theme: its background (gradient, colour or picture) with the dim and
 * vignette, an accent glow, and a mini-player panel at the panel opacity with accent controls.
 */
@Composable
private fun BoxScope.ThemePreview(theme: ThemePreset) {
    val colors = PlaylyTheme.colors
    val style = theme.backdrop
    val accent: Brush = theme.gradientValue?.let { g -> AngledGradient(g.colors.map { Color(it) }, g.angle) } ?: SolidColor(Color(theme.accent))
    val accentColor = Color(theme.gradientValue?.colors?.first() ?: theme.accent)
    val back: Brush = ThemePresets.backdropColors(theme)?.let { list ->
        if (list.size == 1) SolidColor(Color(list[0])) else AngledGradient(list.map { Color(it) }, style.gradientValue.angle)
    } ?: SolidColor(if (style.kind == BackdropKind.None) colors.background else colors.surfaceRaised)
    Box(Modifier.matchParentSize().background(back))
    if (style.kind == BackdropKind.Image) {
        val context = LocalContext.current
        val file by produceState<File?>(null, theme.image) {
            value = withContext(Dispatchers.IO) { ThemeImageStore.fileIn(context, theme.image) }
        }
        file?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
    }
    if (style.kind == BackdropKind.Cover) {
        PlaylyIcon(R.drawable.ic_album, contentDescription = null, tint = colors.textMuted, size = 28.dp, modifier = Modifier.align(Alignment.Center))
    }
    val shown = style.kind != BackdropKind.None
    if (shown && style.dim > 0f) Box(Modifier.matchParentSize().background(colors.background.copy(alpha = style.dim)))
    val vignette = if (shown) BackdropRules.vignette(style.vignette, style.vignetteSize, style.vignetteSoftness) else null
    if (vignette != null) {
        Box(
            Modifier.matchParentSize().drawBehind {
                val radius = hypot(size.width, size.height) / 2f * vignette.end
                drawRect(
                    Brush.radialGradient(
                        0f to Color.Transparent,
                        (vignette.start / vignette.end) to Color.Transparent,
                        1f to Color.Black.copy(alpha = vignette.alpha),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = radius,
                    ),
                )
            },
        )
    }
    // The accent: a glow with a disc (the standard tile shows the reset sign in it).
    Box(Modifier.align(Alignment.TopCenter).padding(top = 14.dp).size(44.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().clip(CircleShape).background(accentColor.copy(alpha = 0.18f)))
        if (theme.isStandard) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(colors.element), contentAlignment = Alignment.Center) {
                PlaylyIcon(R.drawable.ic_restore, contentDescription = null, tint = colors.textPrimary, size = 18.dp)
            }
        } else {
            Box(Modifier.size(28.dp).clip(CircleShape).background(accent))
        }
    }
    // Mini-player panel.
    val panelAlpha = if (shown) style.uiOpacity else 1f
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(6.dp)
            .clip(PlaylyTheme.shapes.small)
            .background(colors.surfaceRaised.copy(alpha = panelAlpha))
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.fillMaxWidth(0.9f).height(3.dp).clip(CircleShape).background(colors.textPrimary.copy(alpha = 0.8f)))
                Box(Modifier.fillMaxWidth(0.55f).height(3.dp).clip(CircleShape).background(colors.textMuted))
            }
            Box(Modifier.size(14.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                Box(Modifier.size(4.dp).clip(CircleShape).background(Color(AccentColors.textOn(theme.gradientValue?.colors ?: listOf(theme.accent)))))
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).clip(CircleShape).background(colors.track)) {
            Box(Modifier.fillMaxWidth(0.6f).height(2.dp).background(accent))
        }
    }
}

@Composable
private fun SaveTile(onClick: () -> Unit) {
    val colors = PlaylyTheme.colors
    val shape = PlaylyTheme.shapes.medium
    val label = stringResource(R.string.themes_save)
    Column(
        Modifier
            .width(tileWidth())
            .clip(shape)
            .combinedClickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick { onClick(); true }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(TILE_HEIGHT)
                .clip(shape)
                .background(colors.surfaceRaised)
                .border(1.dp, colors.borderSoft, shape),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(colors.element), contentAlignment = Alignment.Center) {
                PlaylyIcon(R.drawable.ic_add, contentDescription = null, tint = colors.textSecondary, size = 22.dp)
            }
        }
        Text(
            label,
            style = PlaylyTheme.typography.caption,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}

@Composable
private fun NameThemeDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val valid = name.isNotBlank()
    val focus = remember { FocusRequester() }
    PlaylyDialog(
        title = stringResource(R.string.themes_save_title),
        confirmLabel = stringResource(R.string.action_save),
        onConfirm = { if (valid) onSave(name.trim()) },
        onDismiss = onDismiss,
        confirmEnabled = valid,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm)) {
            Text(stringResource(R.string.themes_save_message), style = PlaylyTheme.typography.subtitle, color = PlaylyTheme.colors.textMuted)
            PlaylyTextField(
                value = name,
                onValueChange = { name = it.take(ThemePresets.MAX_NAME) },
                label = stringResource(R.string.themes_name),
                focusRequester = focus,
                onImeAction = { if (valid) onSave(name.trim()) },
            )
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

private val TILE_WIDTH = 84.dp
private val TILE_HEIGHT = 108.dp
