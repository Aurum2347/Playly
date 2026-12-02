package com.playly.player.core

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.playly.player.R

/**
 * 2.2 S3: a launcher icon. Each one is an `<activity-alias>` of MainActivity named
 * `.icon.<alias>` in the manifest; exactly one alias is enabled. [background] and [foreground]
 * are the adaptive icon layers (108dp canvas), drawn on top of each other for the in-app preview.
 */
data class AppIcon(
    val id: String,
    val alias: String,
    @StringRes val name: Int,
    @DrawableRes val background: Int,
    @DrawableRes val foreground: Int,
)

object AppIcons {
    const val DEFAULT = "standard"

    /** Package of the aliases (the manifest namespace, also under the .dev / .bench application ids). */
    const val ALIAS_PACKAGE = "com.playly.player.icon"

    val all: List<AppIcon> = listOf(
        AppIcon(DEFAULT, "Standard", R.string.app_icon_standard, R.drawable.ic_launcher_standard_background, R.mipmap.ic_launcher_foreground),
        AppIcon("maxify", "Maxify", R.string.app_icon_maxify, R.drawable.ic_launcher_maxify_background, R.drawable.ic_launcher_maxify_foreground),
        AppIcon("spotly", "Spotly", R.string.app_icon_spotly, R.drawable.ic_launcher_spotly_background, R.drawable.ic_launcher_spotly_foreground),
        AppIcon("coffeely", "Coffeely", R.string.app_icon_coffeely, R.drawable.ic_launcher_coffeely_background, R.drawable.ic_launcher_coffeely_foreground),
        AppIcon("bluetune", "Bluetune", R.string.app_icon_bluetune, R.drawable.ic_launcher_bluetune_background, R.drawable.ic_launcher_bluetune_foreground),
        AppIcon("nothub", "Nothub", R.string.app_icon_nothub, R.drawable.ic_launcher_nothub_background, R.drawable.ic_launcher_nothub_foreground),
        AppIcon("forestune", "Forestune", R.string.app_icon_forestune, R.drawable.ic_launcher_forestune_background, R.drawable.ic_launcher_forestune_foreground),
        AppIcon("darksteel", "Darksteel", R.string.app_icon_darksteel, R.drawable.ic_launcher_darksteel_background, R.drawable.ic_launcher_darksteel_foreground),
        AppIcon("exteraplay", "Exteraplay", R.string.app_icon_exteraplay, R.drawable.ic_launcher_exteraplay_background, R.drawable.ic_launcher_exteraplay_foreground),
        AppIcon("playtochka", "Playtochka", R.string.app_icon_playtochka, R.drawable.ic_launcher_playtochka_background, R.drawable.ic_launcher_playtochka_foreground),
        AppIcon("stream", "Stream", R.string.app_icon_stream, R.drawable.ic_launcher_stream_background, R.drawable.ic_launcher_stream_foreground),
        AppIcon("playlite", "Playlite", R.string.app_icon_playlite, R.drawable.ic_launcher_playlite_background, R.drawable.ic_launcher_playlite_foreground),
        AppIcon("silverwave", "Silverwave", R.string.app_icon_silverwave, R.drawable.ic_launcher_silverwave_background, R.drawable.ic_launcher_silverwave_foreground),
        AppIcon("playddit", "Playddit", R.string.app_icon_playddit, R.drawable.ic_launcher_playddit_background, R.drawable.ic_launcher_playddit_foreground),
        AppIcon("tiktune", "Tiktune", R.string.app_icon_tiktune, R.drawable.ic_launcher_tiktune_background, R.drawable.ic_launcher_tiktune_foreground),
        AppIcon("teleplay", "Teleplay", R.string.app_icon_teleplay, R.drawable.ic_launcher_teleplay_background, R.drawable.ic_launcher_teleplay_foreground),
        AppIcon("oneplay", "Oneplay", R.string.app_icon_oneplay, R.drawable.ic_launcher_oneplay_background, R.drawable.ic_launcher_oneplay_foreground),
    )

    val ids: List<String> = all.map { it.id }

    fun find(id: String?): AppIcon = all.firstOrNull { it.id == id } ?: all.first()

    fun className(icon: AppIcon): String = "$ALIAS_PACKAGE.${icon.alias}"
}

/** Pure rules of the icon switch (unit-tested). */
object AppIconRules {
    /** A stored id that is gone (or never was) falls back to the standard icon. */
    fun resolve(id: String?, known: List<String> = AppIcons.ids): String = if (id != null && id in known) id else AppIcons.DEFAULT

    /**
     * Alias changes that leave only [wanted] enabled: the wanted one first (so the app never has
     * no launcher entry, not even for a moment), then the others that are enabled now. Empty
     * when the launcher already shows [wanted] and nothing else.
     */
    fun plan(wanted: String, enabled: Set<String>): List<Pair<String, Boolean>> {
        val turnOn = if (wanted in enabled) emptyList() else listOf(wanted to true)
        return turnOn + enabled.filter { it != wanted }.sorted().map { it to false }
    }

    /**
     * Whether an alias shows in the launcher, from PackageManager's state: [state] is
     * COMPONENT_ENABLED_STATE_* (0 default, 1 enabled, 2+ disabled); by default only the standard one is on.
     */
    fun isEnabled(id: String, state: Int): Boolean = when (state) {
        STATE_ENABLED -> true
        STATE_DEFAULT -> id == AppIcons.DEFAULT
        else -> false
    }

    private const val STATE_DEFAULT = 0
    private const val STATE_ENABLED = 1
}
