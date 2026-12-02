package com.playly.player.playback

import com.playly.player.core.AppIconRules
import com.playly.player.core.AppIcons
import kotlin.math.roundToInt

/**
 * 2.3 S7: a track without a cover shows the chosen Playly app icon in the notification, the
 * lock screen and the system media controls instead of the system placeholder. Pure rules
 * (unit-tested); [ArtworkBitmapLoader] draws the icon.
 *
 * Every session artwork URI carries the icon id as the [PARAM] query parameter. It only busts
 * caches: Media3 reloads artwork when the metadata changes, and its CacheBitmapLoader keys by
 * URI, so a new icon id in the URI of the current item makes the system ask for a new bitmap.
 * The drawn icon is always [current].
 */
object IconArtwork {
    const val PARAM = "icon"

    /** Edge of the rendered icon: the size of the covers (enough for the lock screen, small for binder). */
    const val EDGE_PX = 512

    /** The adaptive icon canvas and the part of it the art shows (launchers show 72dp; a bit more keeps the logo whole). */
    const val CANVAS_DP = 108f
    const val VISIBLE_DP = 84f

    /** The icon the app uses now; set by the playback service from the `app_icon` setting. */
    @Volatile
    var current: String = AppIcons.DEFAULT
        private set

    /** Takes the stored setting (unknown ids: the standard icon). True when the icon changed. */
    fun select(stored: String?): Boolean {
        val key = AppIconRules.resolve(stored)
        if (key == current) return false
        current = key
        return true
    }

    /** What the art shows: the track's own cover when it loaded, else the app icon [iconKey]. */
    fun sourceFor(coverLoaded: Boolean, iconKey: String = current): ArtSource =
        if (coverLoaded) ArtSource.Cover else ArtSource.Icon(AppIconRules.resolve(iconKey))

    /** Whether an artwork URI built for [paramKey] is stale for the icon [key]. */
    fun isStale(paramKey: String?, key: String = current): Boolean = paramKey != key

    /**
     * Where an adaptive layer goes in a square bitmap of [edgePx]: the [CANVAS_DP] canvas is
     * scaled so that its centred [visibleDp] fill the bitmap, the rest falls off the edges.
     * Returns the layer's left/top (zero or negative) and its edge, both in pixels.
     */
    fun layerBounds(edgePx: Int, visibleDp: Float = VISIBLE_DP): LayerBounds {
        require(edgePx > 0) { "edgePx must be positive" }
        val visible = visibleDp.coerceIn(1f, CANVAS_DP)
        val size = (edgePx * CANVAS_DP / visible).roundToInt()
        val offset = -((size - edgePx) / 2)
        return LayerBounds(offset, size)
    }
}

sealed interface ArtSource {
    data object Cover : ArtSource
    data class Icon(val key: String) : ArtSource
}

data class LayerBounds(val offset: Int, val size: Int)
