package com.playly.player.core.i18n

import java.util.Locale

/**
 * The built-in UI languages (the same list as desktop Playly 2.1: 38 official + 6 just for fun).
 *
 * Official languages are plain `values-<language>` resources and are listed in locales_config, so
 * Android 13+ shows them in the system "App languages" page too. Fun languages are their base
 * language in a private-use region of ISO 3166 (QM–QZ: `values-en-rQP` pirate, `values-ru-rQL`
 * lolcat …): a missing string falls back to English or Russian, plural forms and dates follow the
 * base language, and the system never offers or picks them. (Not BCP 47 variants such as
 * `b+en+pirate`: AGP's resource compiler drops the variant and the link fails.)
 */
data class AppLanguage(
    /** Stable id, saved in preferences; the same ids as desktop Playly. */
    val id: String,
    val flag: String,
    /** The language's name in itself. */
    val nativeName: String,
    val isFun: Boolean = false,
    /** BCP 47 base tag of the resources (ru, pt-BR, zh-TW …). */
    val tag: String = id,
    /** Fun languages: the private-use region of the resources (values-<tag>-r<region>). */
    val region: String? = null,
    val rtl: Boolean = false,
) {
    /** The locale the app's Configuration gets for this language. */
    val locale: Locale
        get() = if (region == null) Locale.forLanguageTag(tag)
        else Locale.Builder().setLanguageTag(tag).setRegion(region).build()
}

object AppLanguages {
    private fun o(id: String, flag: String, name: String, rtl: Boolean = false) = AppLanguage(id, flag, name, rtl = rtl)
    private fun f(id: String, flag: String, name: String, base: String, region: String) =
        AppLanguage(id, flag, name, isFun = true, tag = base, region = region)

    val ALL: List<AppLanguage> = listOf(
        o("ru", "🇷🇺", "Русский"),
        o("en", "🇬🇧", "English"),
        o("uk", "🇺🇦", "Українська"),
        o("be", "🇧🇾", "Беларуская"),
        o("kk", "🇰🇿", "Қазақша"),
        o("uz", "🇺🇿", "Oʻzbekcha"),
        o("az", "🇦🇿", "Azərbaycanca"),
        o("ka", "🇬🇪", "ქართული"),
        o("hy", "🇦🇲", "Հայերեն"),
        o("pl", "🇵🇱", "Polski"),
        o("cs", "🇨🇿", "Čeština"),
        o("sk", "🇸🇰", "Slovenčina"),
        o("bg", "🇧🇬", "Български"),
        o("sr", "🇷🇸", "Српски"),
        o("de", "🇩🇪", "Deutsch"),
        o("fr", "🇫🇷", "Français"),
        o("es", "🇪🇸", "Español"),
        o("it", "🇮🇹", "Italiano"),
        o("pt-BR", "🇧🇷", "Português (Brasil)"),
        o("pt-PT", "🇵🇹", "Português (Portugal)"),
        o("nl", "🇳🇱", "Nederlands"),
        o("sv", "🇸🇪", "Svenska"),
        o("fi", "🇫🇮", "Suomi"),
        o("ro", "🇷🇴", "Română"),
        o("hu", "🇭🇺", "Magyar"),
        o("el", "🇬🇷", "Ελληνικά"),
        o("tr", "🇹🇷", "Türkçe"),
        o("zh-CN", "🇨🇳", "简体中文"),
        o("zh-TW", "🇹🇼", "繁體中文"),
        o("ja", "🇯🇵", "日本語"),
        o("ko", "🇰🇷", "한국어"),
        o("id", "🇮🇩", "Bahasa Indonesia"),
        o("vi", "🇻🇳", "Tiếng Việt"),
        o("th", "🇹🇭", "ไทย"),
        o("hi", "🇮🇳", "हिन्दी"),
        o("ar", "🇸🇦", "العربية", rtl = true),
        o("fa", "🇮🇷", "فارسی", rtl = true),
        o("he", "🇮🇱", "עברית", rtl = true),
        f("pirate-ru", "🏴‍☠️", "Пиратский", "ru", "QP"),
        f("pirate-en", "🏴‍☠️", "Pirate Speak", "en", "QP"),
        f("lolcat-ru", "🐱", "ЛОЛКОТ", "ru", "QL"),
        f("lolcat-en", "🐱", "LOLCAT", "en", "QL"),
        f("morse", "📡", "−− −−− ·−· ··· ·", "en", "QM"),
        // Latin as English text in region QV: Android has no Latin plural rules (all would be "other").
        f("la", "🏛️", "Latina", "en", "QV"),
    )

    val official: List<AppLanguage> = ALL.filter { !it.isFun }
    val funLanguages: List<AppLanguage> = ALL.filter { it.isFun }

    private val byId = ALL.associateBy { it.id }

    fun byId(id: String?): AppLanguage? = id?.let(byId::get)

    /** Old Android codes of Hebrew and Indonesian, and languages whose speakers usually read Russian. */
    private val RU_FALLBACK = setOf("ky", "tg", "tk", "os", "ba", "tt", "cv", "sah", "ce", "mo")

    /**
     * The official language for the device's preferred languages ([tags], BCP 47, most preferred
     * first): exact match, then the base language (pt and zh by region/script), then Russian for
     * the [RU_FALLBACK] languages; English when nothing fits. Fun languages are never picked.
     */
    fun detect(tags: List<String>): String {
        for (raw in tags) {
            if (raw.isBlank()) continue
            val tag = raw.replace('_', '-').lowercase(Locale.ROOT)
            official.firstOrNull { it.id.lowercase(Locale.ROOT) == tag }?.let { return it.id }
            val parts = tag.split('-')
            val rest = parts.drop(1)
            when (parts[0]) {
                "zh" -> return if (rest.any { it in setOf("hant", "tw", "hk", "mo") }) "zh-TW" else "zh-CN"
                "pt" -> return if (rest.any { it in setOf("pt", "ao", "mz", "cv", "gw", "st", "tl") }) "pt-PT" else "pt-BR"
            }
            val lang = when (parts[0]) {
                "iw" -> "he"
                "in" -> "id"
                else -> parts[0]
            }
            official.firstOrNull { it.id == lang }?.let { return it.id }
            if (lang in RU_FALLBACK) return "ru"
        }
        return "en"
    }

    /**
     * An official [language]'s name in [ui] from the system's locale data, capitalised ("Немецкий",
     * "German"); Chinese by script ("Chinese (Simplified)"). Fun languages have string resources.
     */
    fun displayName(language: AppLanguage, ui: Locale): String {
        val tag = when (language.id) {
            "zh-CN" -> "zh-Hans"
            "zh-TW" -> "zh-Hant"
            else -> language.tag
        }
        // Fun UI languages (private-use regions) read names like their base language.
        val inLocale = Locale.forLanguageTag(ui.language)
        val name = Locale.forLanguageTag(tag).getDisplayName(inLocale)
        if (name.isEmpty()) return language.nativeName
        return name.substring(0, 1).uppercase(inLocale) + name.substring(1)
    }

    /** The language a stored locale tag (e.g. from Android 13+ app languages) stands for. */
    fun fromTag(tag: String): AppLanguage? = byId(detectOrNull(tag))

    private fun detectOrNull(tag: String): String? {
        val id = detect(listOf(tag))
        return if (id == "en" && !tag.lowercase(Locale.ROOT).startsWith("en")) null else id
    }
}
