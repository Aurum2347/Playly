package com.playly.player.designsystem.components

import androidx.annotation.DrawableRes
import com.citypulso.pulsoicon.PulsoIconSpec
import com.citypulso.pulsoicon.PulsoIcons
import com.citypulso.pulsoicon.icons.ArrowUpDown
import com.citypulso.pulsoicon.icons.Heart
import com.citypulso.pulsoicon.icons.House
import com.citypulso.pulsoicon.icons.Library
import com.citypulso.pulsoicon.icons.ListMusic
import com.citypulso.pulsoicon.icons.ListOrdered
import com.citypulso.pulsoicon.icons.Pause
import com.citypulso.pulsoicon.icons.Play
import com.citypulso.pulsoicon.icons.Plus
import com.citypulso.pulsoicon.icons.RefreshCw
import com.citypulso.pulsoicon.icons.Repeat
import com.citypulso.pulsoicon.icons.Repeat1
import com.citypulso.pulsoicon.icons.Search
import com.citypulso.pulsoicon.icons.Settings
import com.citypulso.pulsoicon.icons.Shuffle
import com.citypulso.pulsoicon.icons.Trash2
import com.playly.player.R

/**
 * Our Lucide drawables that have a hand-made motion in PulsoIcon (ISC, pulsoicon.com): the same
 * drawing, so the animated and the still icon look alike. Only the icons named here are kept by R8.
 */
object AnimatedIcons {
    /** The PulsoIcon for [icon] and whether to draw its solid variant, or null when it has none. */
    fun specFor(@DrawableRes icon: Int): Pair<PulsoIconSpec, Boolean>? = when (icon) {
        R.drawable.ic_favorite -> PulsoIcons.Heart to true
        R.drawable.ic_favorite_border -> PulsoIcons.Heart to false
        R.drawable.ic_play -> PulsoIcons.Play to true
        R.drawable.ic_pause -> PulsoIcons.Pause to true
        R.drawable.ic_shuffle -> PulsoIcons.Shuffle to false
        R.drawable.ic_repeat -> PulsoIcons.Repeat to false
        R.drawable.ic_repeat_one -> PulsoIcons.Repeat1 to false
        R.drawable.ic_queue_music -> PulsoIcons.ListOrdered to false
        R.drawable.ic_search -> PulsoIcons.Search to false
        R.drawable.ic_home -> PulsoIcons.House to false
        R.drawable.ic_library -> PulsoIcons.Library to false
        R.drawable.ic_playlists -> PulsoIcons.ListMusic to false
        R.drawable.ic_delete -> PulsoIcons.Trash2 to false
        R.drawable.ic_add -> PulsoIcons.Plus to false
        R.drawable.ic_sort -> PulsoIcons.ArrowUpDown to false
        R.drawable.ic_settings -> PulsoIcons.Settings to false
        R.drawable.ic_refresh -> PulsoIcons.RefreshCw to false
        else -> null
    }
}
