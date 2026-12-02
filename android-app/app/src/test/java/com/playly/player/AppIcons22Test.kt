package com.playly.player

import com.playly.player.core.AppIconRules
import com.playly.player.core.AppIcons
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Playly 2.2 S3: launcher icons are activity-aliases; one is enabled at a time. */
class AppIcons22Test {
    private val android = "http://schemas.android.com/apk/res/android"

    @Test
    fun idsAndAliasesAreUniqueAndStandardComesFirst() {
        assertEquals(AppIcons.all.size, AppIcons.ids.toSet().size)
        assertEquals(AppIcons.all.size, AppIcons.all.map { it.alias }.toSet().size)
        assertEquals(AppIcons.DEFAULT, AppIcons.all.first().id)
        assertEquals(17, AppIcons.all.size)
        assertTrue(AppIcons.ids.all { it.matches(Regex("[a-z]+")) })
    }

    @Test
    fun manifestHasOneLauncherAliasPerIcon() {
        val file = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml").map(::File).first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file)
        val aliases = doc.getElementsByTagName("activity-alias").let { list -> (0 until list.length).map { list.item(it) as Element } }
        val byName = aliases.associateBy { it.getAttributeNS(android, "name") }
        AppIcons.all.forEach { icon ->
            val alias = byName[".icon.${icon.alias}"] ?: error("no alias for ${icon.id}")
            assertEquals(".MainActivity", alias.getAttributeNS(android, "targetActivity"))
            assertEquals("true", alias.getAttributeNS(android, "exported"))
            assertEquals((icon.id == AppIcons.DEFAULT).toString(), alias.getAttributeNS(android, "enabled"))
            assertEquals("@string/app_name", alias.getAttributeNS(android, "label"))
            assertTrue(alias.getElementsByTagName("category").length == 1)
            assertEquals("com.playly.player.icon.${icon.alias}", AppIcons.className(icon))
        }
        assertEquals(AppIcons.all.size, aliases.size)
        // MainActivity itself no longer shows in the launcher.
        val launchers = doc.getElementsByTagName("category").let { list -> (0 until list.length).map { list.item(it) as Element } }
            .filter { it.getAttributeNS(android, "name") == "android.intent.category.LAUNCHER" }
        assertTrue(launchers.all { (it.parentNode.parentNode as Element).tagName == "activity-alias" })
    }

    @Test
    fun unknownIdsFallBackToStandard() {
        assertEquals("maxify", AppIconRules.resolve("maxify"))
        assertEquals(AppIcons.DEFAULT, AppIconRules.resolve("gone"))
        assertEquals(AppIcons.DEFAULT, AppIconRules.resolve(null))
    }

    @Test
    fun planEnablesTheWantedOneBeforeDisablingTheRest() {
        assertEquals(listOf("maxify" to true, "standard" to false), AppIconRules.plan("maxify", setOf("standard")))
        assertEquals(listOf("spotly" to false, "standard" to false), AppIconRules.plan("maxify", setOf("standard", "maxify", "spotly")))
        assertEquals(listOf("standard" to true), AppIconRules.plan("standard", emptySet()))
    }

    @Test
    fun planIsEmptyWhenTheLauncherAlreadyMatches() {
        assertTrue(AppIconRules.plan("standard", setOf("standard")).isEmpty())
        assertTrue(AppIconRules.plan("teleplay", setOf("teleplay")).isEmpty())
    }

    @Test
    fun defaultStateMeansOnlyStandardIsShown() {
        assertTrue(AppIconRules.isEnabled("standard", 0))
        assertTrue(!AppIconRules.isEnabled("maxify", 0))
        assertTrue(AppIconRules.isEnabled("maxify", 1))
        assertTrue(!AppIconRules.isEnabled("standard", 2))
        assertTrue(!AppIconRules.isEnabled("standard", 3))
    }
}
