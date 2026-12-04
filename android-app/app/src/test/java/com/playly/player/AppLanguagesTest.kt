package com.playly.player

import com.playly.player.core.i18n.AppLanguage
import com.playly.player.core.i18n.AppLanguages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/** UI languages: the list, detection by the device languages, resources and locale config in step. */
class AppLanguagesTest {
    @Test
    fun `38 official and 6 fun languages with unique ids`() {
        assertEquals(38, AppLanguages.official.size)
        assertEquals(listOf("pirate-ru", "pirate-en", "lolcat-ru", "lolcat-en", "morse", "la"), AppLanguages.funLanguages.map { it.id })
        assertEquals(AppLanguages.ALL.size, AppLanguages.ALL.map { it.id }.toSet().size)
        assertEquals(setOf("ar", "fa", "he"), AppLanguages.ALL.filter { it.rtl }.map { it.id }.toSet())
    }

    @Test
    fun `detect follows the device languages`() {
        fun d(vararg tags: String) = AppLanguages.detect(tags.toList())
        assertEquals("de", d("de-DE"))
        assertEquals("ru", d("ru-RU", "en-US"))
        assertEquals("pt-BR", d("pt"))
        assertEquals("pt-BR", d("pt-BR"))
        assertEquals("pt-PT", d("pt-PT"))
        assertEquals("pt-PT", d("pt-AO"))
        assertEquals("zh-CN", d("zh"))
        assertEquals("zh-CN", d("zh-Hans-CN"))
        assertEquals("zh-TW", d("zh-Hant-HK"))
        assertEquals("zh-TW", d("zh-TW"))
        assertEquals("he", d("iw-IL"))
        assertEquals("he", d("he"))
        assertEquals("id", d("in-ID"))
        assertEquals("sr", d("sr-Latn-RS"))
        assertEquals("ru", d("ky-KG"))
        assertEquals("ru", d("tt"))
        // The first language Playly knows wins; nothing known: English.
        assertEquals("fr", d("sw-KE", "fr-FR"))
        assertEquals("en", d("sw-KE"))
        assertEquals("en", d())
        assertEquals("uk", d("uk_UA"))
    }

    @Test
    fun `fun languages are never detected`() {
        val funIds = AppLanguages.funLanguages.map { it.id }.toSet()
        val tags = listOf("en-QP", "ru-QL", "la", "la-VA", "en-QM", "ru-QP", "en-QV")
        tags.forEach { assertTrue(it, AppLanguages.detect(listOf(it)) !in funIds) }
    }

    @Test
    fun `fun locales are the base language in a private-use region`() {
        fun tag(id: String) = AppLanguages.byId(id)!!.locale.toLanguageTag()
        assertEquals("en-QP", tag("pirate-en"))
        assertEquals("ru-QP", tag("pirate-ru"))
        assertEquals("ru-QL", tag("lolcat-ru"))
        assertEquals("en-QM", tag("morse"))
        assertEquals("en-QV", tag("la"))
        assertEquals("pt-BR", tag("pt-BR"))
        assertEquals("zh-TW", tag("zh-TW"))
    }

    @Test
    fun `fromTag maps system app-language tags back`() {
        assertEquals("de", AppLanguages.fromTag("de-AT")?.id)
        assertEquals("en", AppLanguages.fromTag("en-GB")?.id)
        assertEquals(null, AppLanguages.fromTag("sw"))
    }

    @Test
    fun `names in the UI language are capitalised`() {
        val de = AppLanguages.byId("de")!!
        assertEquals("Немецкий", AppLanguages.displayName(de, Locale.forLanguageTag("ru")))
        assertEquals("German", AppLanguages.displayName(de, Locale.ENGLISH))
        // A fun UI language reads names like its base language.
        assertEquals("German", AppLanguages.displayName(de, AppLanguages.byId("pirate-en")!!.locale))
        assertTrue(AppLanguages.displayName(AppLanguages.byId("zh-TW")!!, Locale.ENGLISH).contains("Traditional"))
    }

    private fun folder(language: AppLanguage): String = when {
        language.id == "ru" -> "values"
        language.region != null -> "values-${language.tag}-r${language.region}"
        language.id == "he" -> "values-iw"
        language.id == "id" -> "values-in"
        language.tag.contains('-') -> "values-" + language.tag.replace("-", "-r")
        else -> "values-${language.tag}"
    }

    @Test
    fun `every language has its strings and official ones are in locales_config`() {
        val res = File("src/main/res")
        AppLanguages.ALL.forEach { assertTrue(folder(it), File(res, folder(it) + "/strings.xml").isFile) }
        val config = File(res, "xml/locales_config.xml").readText()
        val listed = Regex("""android:name="([^"]+)"""").findAll(config).map { it.groupValues[1] }.toList()
        assertEquals(AppLanguages.official.map { it.id }, listed)
    }
}
