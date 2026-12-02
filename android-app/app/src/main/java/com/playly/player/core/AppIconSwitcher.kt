package com.playly.player.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * 2.2 S3: shows the chosen [AppIcon] in the launcher by enabling its activity-alias and disabling
 * the rest, without killing the app. Launchers pick the change up on their own, some after a few seconds.
 * Call off the main thread: PackageManager calls go through binder.
 */
class AppIconSwitcher(private val context: Context) {
    private val packageManager: PackageManager get() = context.packageManager

    private fun component(icon: AppIcon) = ComponentName(context.packageName, AppIcons.className(icon))

    /** Ids of the aliases the launcher shows now. */
    fun enabledIds(): Set<String> = AppIcons.all.filter { icon ->
        val state = runCatching { packageManager.getComponentEnabledSetting(component(icon)) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        AppIconRules.isEnabled(icon.id, state)
    }.mapTo(LinkedHashSet()) { it.id }

    /** Makes the launcher show [id] (unknown ids: the standard icon). True when something changed. */
    fun apply(id: String?): Boolean {
        val plan = AppIconRules.plan(AppIconRules.resolve(id), enabledIds())
        plan.forEach { (iconId, on) ->
            val state = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            runCatching {
                packageManager.setComponentEnabledSetting(component(AppIcons.find(iconId)), state, PackageManager.DONT_KILL_APP)
            }.onFailure { ErrorLog.record("AppIcon", "Could not switch the launcher icon", it) }
        }
        return plan.isNotEmpty()
    }
}
