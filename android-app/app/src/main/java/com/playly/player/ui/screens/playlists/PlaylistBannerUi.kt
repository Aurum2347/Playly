package com.playly.player.ui.screens.playlists

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.playly.player.R
import com.playly.player.data.playlists.BannerRules
import com.playly.player.data.playlists.PlaylistBanner
import com.playly.player.data.settings.BackdropRules
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylySheet
import java.io.File
import kotlin.math.roundToInt

/** The banner picture, decoded once per file (Coil keeps it in memory); null while loading or gone. */
@Composable
internal fun rememberBannerBitmap(file: File?): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, file?.path) {
        value = file?.let {
            try {
                val request = ImageRequest.Builder(context).data(it).size(BANNER_PX).memoryCacheKey("banner#${it.path}").allowHardware(true).build()
                (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
    }
    return bitmap
}

/** The picture placed like the background ([BackdropRules.place]); [fade] lets it melt into the page below. */
@Composable
internal fun BannerPicture(bitmap: ImageBitmap, banner: PlaylistBanner, modifier: Modifier = Modifier, fade: Boolean = true) {
    Canvas(
        modifier
            .clipToBounds()
            .then(if (fade) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier),
    ) {
        val p = BackdropRules.place(bitmap.width.toFloat(), bitmap.height.toFloat(), size.width, size.height, banner.scale, banner.offsetX, banner.offsetY)
        drawImage(
            image = bitmap,
            dstOffset = IntOffset(p.left.roundToInt(), p.top.roundToInt()),
            dstSize = IntSize(p.width.roundToInt(), p.height.roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
        if (fade) {
            drawRect(
                Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black.copy(alpha = 0.85f), 1f to Color.Transparent, startY = 0f, endY = size.height),
                blendMode = BlendMode.DstIn,
            )
        }
    }
}

/**
 * Places a banner: drag to move, pinch to zoom, TalkBack actions for both; Save keeps it,
 * Cancel throws the draft (and a freshly imported picture) away.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaylistBannerEditor(
    draft: PlaylistBanner,
    file: File,
    hasSaved: Boolean,
    onChange: (PlaylistBanner) -> Unit,
    onPickOther: () -> Unit,
    onRemove: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val bitmap = rememberBannerBitmap(file)
    val latestDraft by rememberUpdatedState(draft)
    val latestChange by rememberUpdatedState(onChange)
    val labels = listOf(
        stringResource(R.string.backdrop_move_left), stringResource(R.string.backdrop_move_right),
        stringResource(R.string.backdrop_move_up), stringResource(R.string.backdrop_move_down),
        stringResource(R.string.backdrop_zoom_in), stringResource(R.string.backdrop_zoom_out),
        stringResource(R.string.backdrop_center),
    )
    val description = stringResource(R.string.banner_preview)
    val step = BackdropRules.OFFSET_STEP
    // Save and Remove close the sheet too; only a plain dismiss (back, swipe, Cancel) cancels.
    val committed = androidx.compose.runtime.remember { booleanArrayOf(false) }
    PlaylySheet(onDismiss = { if (!committed[0]) onCancel() }) { close ->
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(
                stringResource(R.string.banner_title),
                style = PlaylyTheme.typography.title,
                color = PlaylyTheme.colors.textPrimary,
                modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.sm).semantics { heading() },
            )
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PlaylyTheme.spacing.page),
            ) {
                val boxW = constraints.maxWidth.toFloat()
                val height = BannerRules.heightFor(maxWidth.value).dp
                val modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .clip(PlaylyTheme.shapes.medium)
                    .then(
                        if (bitmap != null) {
                            Modifier.pointerInput(bitmap, boxW) {
                                detectTransformGestures { centroid, pan, zoom, _ ->
                                    val imgW = bitmap.width.toFloat()
                                    val imgH = bitmap.height.toFloat()
                                    val w = size.width.toFloat()
                                    val h = size.height.toFloat()
                                    var next = BannerRules.pan(latestDraft, pan.x, pan.y, imgW, imgH, w, h)
                                    // 2.1: the pinch grows from the point between the fingers, not the middle.
                                    if (zoom != 1f) next = BannerRules.zoomAt(next, zoom, centroid.x, centroid.y, imgW, imgH, w, h)
                                    latestChange(next)
                                }
                            }
                        } else {
                            Modifier
                        },
                    )
                    .semantics {
                        contentDescription = description
                        if (bitmap != null) {
                            customActions = listOf(
                                CustomAccessibilityAction(labels[0]) { onChange(BannerRules.nudge(draft, -step, 0f)); true },
                                CustomAccessibilityAction(labels[1]) { onChange(BannerRules.nudge(draft, step, 0f)); true },
                                CustomAccessibilityAction(labels[2]) { onChange(BannerRules.nudge(draft, 0f, -step)); true },
                                CustomAccessibilityAction(labels[3]) { onChange(BannerRules.nudge(draft, 0f, step)); true },
                                CustomAccessibilityAction(labels[4]) { onChange(BannerRules.zoom(draft, 1f + BackdropRules.SCALE_STEP)); true },
                                CustomAccessibilityAction(labels[5]) { onChange(BannerRules.zoom(draft, 1f / (1f + BackdropRules.SCALE_STEP))); true },
                                CustomAccessibilityAction(labels[6]) { onChange(draft.copy(offsetX = 0f, offsetY = 0f, scale = 1f)); true },
                            )
                        }
                    }
                if (bitmap != null) {
                    BannerPicture(bitmap, draft, modifier, fade = false)
                } else {
                    Spacer(modifier)
                }
            }
            Text(
                stringResource(R.string.banner_hint),
                style = PlaylyTheme.typography.subtitle,
                color = PlaylyTheme.colors.textMuted,
                modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xs),
            )
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
                verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
            ) {
                PlaylyButton(stringResource(R.string.banner_save), onClick = { committed[0] = true; close(onSave) })
                PlaylyButton(stringResource(R.string.banner_other), onClick = onPickOther, style = PlaylyButtonStyle.Secondary)
                PlaylyButton(stringResource(R.string.backdrop_center), onClick = { onChange(draft.copy(offsetX = 0f, offsetY = 0f, scale = 1f)) }, style = PlaylyButtonStyle.Text)
                if (hasSaved) PlaylyButton(stringResource(R.string.banner_remove), onClick = { committed[0] = true; close(onRemove) }, style = PlaylyButtonStyle.Danger)
                PlaylyButton(stringResource(R.string.action_cancel), onClick = { close {} }, style = PlaylyButtonStyle.Text)
            }
            Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
        }
    }
}

/** The banner behind the top of a playlist's header. */
@Composable
internal fun PlaylistBannerBackground(banner: PlaylistBanner, file: File, modifier: Modifier = Modifier) {
    val bitmap = rememberBannerBitmap(file) ?: return
    BoxWithConstraints(modifier.fillMaxWidth().clearAndSetSemantics { }) {
        BannerPicture(bitmap, banner, Modifier.fillMaxWidth().height(BannerRules.heightFor(maxWidth.value).dp))
    }
}

private const val BANNER_PX = 1600
