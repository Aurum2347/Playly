package com.playly.player.playback

import android.os.Build

/**
 * Known faults of vendor system media controls.
 *
 * HyperOS / MIUI (checked on HyperOS 1.0, Android 13, Redmi Note 11 Pro+ 5G): as soon as the
 * session carries even one custom action (heart, shuffle, repeat), the shade loses the seek bar
 * on its next relayout, after a seek or when the player is expanded. Both times then stack in
 * the middle. With the standard previous / play / next only, the bar stays. Measured by turning
 * the session additions off one by one on the phone; plain Media3 with any custom button breaks.
 */
object ShadeQuirks {

    /** True when the system media controls must not get custom buttons on this device. */
    fun noCustomButtons(): Boolean = noCustomButtons(
        manufacturer = Build.MANUFACTURER,
        brand = Build.BRAND,
        miuiVersion = systemProperty("ro.miui.ui.version.name"),
        hyperOsVersion = systemProperty("ro.mi.os.version.name"),
    )

    /** Pure rule: a Xiaomi / Redmi / POCO build or any MIUI / HyperOS version property. */
    fun noCustomButtons(manufacturer: String?, brand: String?, miuiVersion: String?, hyperOsVersion: String?): Boolean {
        if (!miuiVersion.isNullOrBlank() || !hyperOsVersion.isNullOrBlank()) return true
        return listOfNotNull(manufacturer, brand).any { it.trim().lowercase() in XIAOMI_NAMES }
    }

    private val XIAOMI_NAMES = setOf("xiaomi", "redmi", "poco")

    @Suppress("PrivateApi")
    private fun systemProperty(key: String): String? = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, key) as? String
    }.getOrNull()
}
