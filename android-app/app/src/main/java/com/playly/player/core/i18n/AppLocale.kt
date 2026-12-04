package com.playly.player.core.i18n

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which UI language Playly shows, and putting it into every Context the app reads strings from.
 *
 * The choice (null = "System default") is kept in a small SharedPreferences file, read synchronously
 * because Activity/Service contexts are built before any coroutine runs. "System default" means
 * [AppLanguages.detect] over the device languages, not Android's own resource fallback (which would
 * fall to the Russian default resources for, say, Swahili; desktop picks English there too).
 *
 * Android 13+: an official choice is mirrored to [LocaleManager] so the system "App languages" page
 * shows and can change it; a language set there wins over the stored one. Fun languages exist only
 * here (the system page shows "System default" while one is on).
 *
 * The Activity is wrapped in [MainActivity.attachBaseContext] and recreated on a change; the service
 * and the Application resolve [resources] on every call, so a notification or widget built after the
 * change already speaks the new language.
 */
object AppLocale {
    private const val PREFS = "playly_locale"
    private const val KEY = "language"

    @Volatile private var loaded = false
    @Volatile private var chosenId: String? = null

    private val _changes = MutableStateFlow(0)
    /** Bumps when the UI language changes, so long-lived parts (notification, widgets) redraw. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    /** The language picked in Playly or in the system settings; null = System default. */
    fun chosen(context: Context): AppLanguage? {
        ensureLoaded(context)
        return AppLanguages.byId(chosenId)
    }

    /** The language the UI shows now. */
    fun effective(context: Context): AppLanguage = chosen(context) ?: systemLanguage()

    /** The language "System default" stands for on this device. */
    fun systemLanguage(): AppLanguage {
        val locales = Resources.getSystem().configuration.locales
        val tags = (0 until locales.size()).map { locales[it].toLanguageTag() }
        return AppLanguages.byId(AppLanguages.detect(tags)) ?: AppLanguages.ALL.first { it.id == "en" }
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            chosenId = readChoice(context)
            loaded = true
        }
    }

    private fun prefs(context: Context) = context.applicationContext.let { it ?: context }
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun readChoice(context: Context): String? {
        val stored = AppLanguages.byId(prefs(context).getString(KEY, null))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val app = appLocales(context)
            if (app != null && !app.isEmpty) {
                // Set in the system "App languages" page (or by Playly): an official language.
                return AppLanguages.fromTag(app[0].toLanguageTag())?.id ?: stored?.takeIf { it.isFun }?.id
            }
            // Empty app locales: System default, unless a fun language is on (the system can't hold it).
            return stored?.takeIf { it.isFun }?.id
        }
        return stored?.id
    }

    private fun appLocales(context: Context): LocaleList? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { context.getSystemService(LocaleManager::class.java)?.applicationLocales }.getOrNull()
        } else null

    /** Re-reads the choice: the system app-language page may have changed it (configuration change). */
    fun reload(context: Context) {
        val before = chosenId
        synchronized(this) {
            chosenId = readChoice(context)
            loaded = true
            cache = null
        }
        if (before != chosenId) _changes.value++
    }

    /**
     * Saves [language] (null = System default) and shows it: on Android 13+ an official language
     * goes to the system too (the system recreates the activity); otherwise [activity] is recreated.
     */
    fun select(activity: Activity, language: AppLanguage?) {
        val context = activity.applicationContext
        prefs(context).edit().apply { if (language == null) remove(KEY) else putString(KEY, language.id) }.apply()
        synchronized(this) {
            chosenId = language?.id
            loaded = true
            cache = null
        }
        _changes.value++
        var systemRecreates = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val manager = context.getSystemService(LocaleManager::class.java)
            val target = if (language != null && !language.isFun) LocaleList(language.locale) else LocaleList.getEmptyLocaleList()
            val current = runCatching { manager?.applicationLocales }.getOrNull()
            if (manager != null && current != target) {
                runCatching { manager.applicationLocales = target }.onSuccess { systemRecreates = true }
            }
        }
        if (!systemRecreates) activity.recreate()
    }

    /** [base] with the UI language applied (for Activity.attachBaseContext, widgets, receivers). */
    fun wrap(base: Context): Context {
        val locale = effective(base).locale
        val config = base.resources.configuration
        if (config.locales.size() > 0 && config.locales[0] == locale && config.locales.size() == 1) return base
        return base.createConfigurationContext(localized(config, locale))
    }

    private class Cached(val base: Configuration, val locale: Locale, val resources: Resources)
    @Volatile private var cache: Cached? = null

    /**
     * Resources in the UI language for a long-lived context whose base resources follow the
     * system ([base] = its base context, [resources] = what it would return). Cached until the
     * language or the base configuration changes (rotation, dark mode).
     */
    fun resources(base: Context, resources: Resources): Resources {
        val locale = effective(base).locale
        val config = resources.configuration
        if (config.locales.size() == 1 && config.locales[0] == locale) return resources
        cache?.let { if (it.locale == locale && it.base == config) return it.resources }
        val localized = base.createConfigurationContext(localized(config, locale)).resources
        cache = Cached(Configuration(config), locale, localized)
        return localized
    }

    private fun localized(config: Configuration, locale: Locale) = Configuration(config).apply {
        setLocale(locale)
        setLayoutDirection(locale)
    }
}
