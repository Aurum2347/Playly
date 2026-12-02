package com.playly.player

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.playly.player.data.settings.AccentChoice
import com.playly.player.data.settings.AccentColors
import com.playly.player.data.settings.AccentGradient
import com.playly.player.data.settings.AccentLibrary
import com.playly.player.data.settings.BackdropKind
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.data.settings.ParticleKind
import com.playly.player.data.settings.SettingsRepository
import com.playly.player.data.settings.ThemeImages
import com.playly.player.data.settings.ThemeLook
import com.playly.player.data.settings.ThemePreset
import com.playly.player.data.settings.ThemePresets
import com.playly.player.data.settings.VisualizerStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.1 stage 4 (4.1, 4.3, 4.4): accent presets, appearance reset, themes and their pictures. */
class Appearance4Test {
    private class MemoryStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }

    private fun <T> withRepo(block: suspend (SettingsRepository) -> T): T = runBlocking { block(SettingsRepository(MemoryStore())) }

    private val default = ThemeLook(AccentChoice.Neutral.argb.toInt(), null, BackdropStyle())

    private fun lookOf(theme: ThemePreset, current: BackdropStyle = BackdropStyle(), wallpaper: String? = null) =
        ThemeLook(theme.accent, theme.gradientValue, ThemePresets.backdropFor(theme, current), wallpaper)

    @Test
    fun accentPresetsAreManyDistinctAndReadOnDark() {
        assertTrue(AccentLibrary.solid.size in 16..20)
        assertTrue(AccentLibrary.gradients.size in 3..6)
        val all = AccentLibrary.all
        assertEquals(all.size, all.map { it.key }.toSet().size)
        assertEquals(AccentLibrary.solid.size, AccentLibrary.solid.map { it.color and 0xFFFFFF }.toSet().size)
        // Monochrome first, and it is the default.
        assertEquals(AccentLibrary.DEFAULT, all.first())
        assertTrue(AccentColors.toHsv(AccentLibrary.DEFAULT.color)[1] < 0.05f)
        for (p in all) {
            assertFalse(p.key, AccentColors.lowContrast(p.fills))
            for (f in p.fills) {
                assertTrue("${p.key} vs dark", AccentColors.contrast(f, AccentLibrary.DARK_BACKGROUND) >= AccentLibrary.MIN_BACKGROUND_CONTRAST)
            }
            p.gradient?.let { g -> assertEquals(g, AccentGradient.decode(g.encode())) }
        }
        // The classic accents stay presets, so older settings keep their names.
        for (choice in AccentChoice.entries) assertTrue(choice.name, AccentLibrary.solid.any { it.color == choice.argb.toInt() })
    }

    @Test
    fun accentPresetMatchingAndDefault() {
        val blue = AccentLibrary.solid.first { it.key == "blue" }
        assertEquals(blue, AccentLibrary.find(blue.color and 0x00FFFFFF, null))
        val sunset = AccentLibrary.gradients.first { it.key == "sunset" }
        val g = sunset.gradient!!
        assertEquals(sunset, AccentLibrary.find(0, g.copy(angle = g.angle + 0.2f)))
        assertNull(AccentLibrary.find(0, g.copy(angle = g.angle + 10f)))
        assertNull(AccentLibrary.find(g.colors[0], null)?.takeIf { it.gradient != null })
        assertTrue(AccentLibrary.isDefault(AccentChoice.Neutral.argb.toInt(), null))
        assertFalse(AccentLibrary.isDefault(AccentChoice.Neutral.argb.toInt(), g))
    }

    @Test
    fun builtInThemesAreWellFormedAndTellApart() {
        assertTrue(ThemePresets.builtIn.size in 10..12)
        val tiles = ThemePresets.tiles(emptyList())
        assertEquals(ThemePresets.standard, tiles.first())
        assertEquals(tiles.size, tiles.map { it.id }.toSet().size)
        for (theme in tiles) {
            assertTrue(theme.isBuiltIn)
            val fills = theme.gradientValue?.colors ?: listOf(theme.accent)
            val back = ThemePresets.backdropColors(theme) ?: listOf(AccentLibrary.DARK_BACKGROUND)
            for (b in back) {
                // Light text must read on the background, the accent must stand out on it.
                assertTrue("${theme.id} text", AccentColors.contrast(AccentColors.WHITE, b) >= 7.0)
                for (f in fills) assertTrue("${theme.id} accent", AccentColors.contrast(f, b) >= ThemePresets.MIN_ACCENT_CONTRAST)
            }
            // Applied, each theme is the active one, and no other tile claims it.
            assertEquals(theme.id, ThemePresets.active(tiles, lookOf(theme))?.id)
        }
    }

    @Test
    fun standardThemeIsActiveForTheDefaults() {
        val tiles = ThemePresets.tiles(emptyList())
        assertEquals(ThemePresets.STANDARD_ID, ThemePresets.active(tiles, default)?.id)
        // A picture background whose file is gone shows the plain one.
        assertEquals(ThemePresets.STANDARD_ID, ThemePresets.active(tiles, default.copy(backdrop = BackdropStyle(kind = BackdropKind.Image)))?.id)
        // Particles of the user's own do not hide the standard look.
        val withSnow = default.copy(backdrop = BackdropStyle(particles = ParticleKind.entries.last()))
        assertEquals(ThemePresets.STANDARD_ID, ThemePresets.active(tiles, withSnow)?.id)
        assertNull(ThemePresets.active(tiles, default.copy(accent = 0xFF123456.toInt())))
    }

    @Test
    fun matchingToleratesRoundTripsButNotRealChanges() {
        val midnight = ThemePresets.builtIn.first { it.id.endsWith("midnight") }
        val look = lookOf(midnight)
        val decoded = com.playly.player.data.settings.BackdropRules.decode(look.backdrop.encode())!!
        val roundTrip = look.copy(backdrop = decoded.copy(dim = decoded.dim + 0.001f), accent = look.accent and 0x00FFFFFF)
        assertTrue(ThemePresets.matches(midnight, roundTrip))
        assertFalse(ThemePresets.matches(midnight, look.copy(backdrop = look.backdrop.copy(dim = 0.4f))))
        assertFalse(ThemePresets.matches(midnight, look.copy(gradient = null)))
        // Placement of a picture does not matter for a gradient background.
        assertTrue(ThemePresets.matches(midnight, look.copy(backdrop = look.backdrop.copy(offsetX = 0.5f, scale = 2f))))
    }

    @Test
    fun applyingKeepsParticlesUnlessTheThemeHasItsOwn() {
        val current = BackdropStyle(particles = ParticleKind.entries.last(), particleDensity = 0.9f)
        val forest = ThemePresets.builtIn.first { it.id.endsWith("forest") }
        val applied = ThemePresets.backdropFor(forest, current)
        assertEquals(current.particles, applied.particles)
        assertEquals(0.9f, applied.particleDensity, 0.0001f)
        assertEquals(BackdropKind.Gradient, applied.kind)
        val own = forest.copy(id = "user:1", name = "Snow", backdrop = forest.backdrop.copy(particles = ParticleKind.entries[1]))
        assertEquals(ParticleKind.entries[1], ThemePresets.backdropFor(own, current).particles)
        assertFalse(ThemePresets.matches(own, lookOf(forest, current)))
    }

    @Test
    fun themePicturesHaveTheirOwnFiles() {
        val name = ThemeImages.imageNameFor("user:1733000000000")
        assertEquals("theme-user1733000000000.jpg", name)
        assertTrue(ThemeImages.isSafeName(name))
        assertFalse(ThemeImages.isSafeName("../x.jpg"))
        assertFalse(ThemeImages.isSafeName("a/b.jpg"))
        val wallpaper = ThemeImages.wallpaperNameFrom(name, 42L)
        assertEquals(name, ThemeImages.sourceOf(wallpaper))
        assertNull(ThemeImages.sourceOf("wallpaper-42.jpg"))
        assertNull(ThemeImages.sourceOf(null))

        val image = BackdropStyle(kind = BackdropKind.Image, dim = 0.45f, offsetX = 0.2f)
        val mine = ThemePresets.fromCurrent("user:1733000000000", "Photo", 0xFF8AB8FF.toInt(), null, image, name)
        assertEquals(name, mine.image)
        // Only a wallpaper made from the theme's own picture counts as it.
        assertTrue(ThemePresets.matches(mine, ThemeLook(mine.accent, null, image, wallpaper)))
        assertFalse(ThemePresets.matches(mine, ThemeLook(mine.accent, null, image, "wallpaper-7.jpg")))
        // No picture background: no picture is kept.
        assertNull(ThemePresets.fromCurrent("user:2", "Plain", 0xFF8AB8FF.toInt(), null, BackdropStyle(), name).image)
    }

    @Test
    fun oldUserThemesStillLoad() {
        // As stage 8 batch C stored them: no "image" field.
        val old = """[{"id":"user:5","name":"Old","accent":-7685889,"backdrop":{"kind":"Image","dim":0.45}},""" +
            """{"id":"user:6","name":"Bad","accent":1,"image":"../../etc"}]"""
        val themes = ThemePresets.decode(old)
        assertEquals(listOf("user:5", "user:6"), themes.map { it.id })
        assertNull(themes[0].image)
        assertTrue(ThemePresets.needsOwnImage(themes[0]))
        assertFalse(ThemePresets.needsOwnImage(themes[1]))
        assertNull(themes[1].image)
        // A legacy picture theme shows whatever wallpaper is in use.
        assertTrue(ThemePresets.matches(themes[0], ThemeLook(themes[0].accent, null, themes[0].backdrop, "wallpaper-9.jpg")))
        assertEquals(themes, ThemePresets.decode(ThemePresets.encode(themes)))
    }

    @Test
    fun deletingAndReplacingDropOnlyUnusedPictures() {
        val a = ThemePreset(id = "user:1", name = "A", accent = 1, image = "theme-user1.jpg")
        val b = ThemePreset(id = "user:2", name = "B", accent = 2, image = "theme-user2.jpg")
        val a2 = ThemePreset(id = "user:3", name = "a", accent = 3, image = "theme-user3.jpg")
        val list = listOf(a, b)
        assertEquals(listOf("theme-user1.jpg"), ThemePresets.orphanImages(list, ThemePresets.remove(list, "user:1")))
        val replaced = ThemePresets.add(list, a2)
        assertEquals(listOf("theme-user1.jpg"), ThemePresets.orphanImages(list + a2, replaced))
        assertTrue(ThemePresets.orphanImages(list, list).isEmpty())
    }

    @Test
    fun appearanceResetRestoresDefaultsAndKeepsThemes() = withRepo { repo ->
        val mine = ThemePreset(id = "user:1", name = "Mine", accent = 0xFF8AB8FF.toInt())
        repo.setAccentStyle(0xFF123456.toInt(), AccentGradient(listOf(0xFF8AB8FF.toInt(), 0xFFBBA6FF.toInt()), 45f))
        repo.setBackdrop(BackdropStyle(kind = BackdropKind.Image, dim = 0.3f, particles = ParticleKind.entries.last()), "wallpaper-1.jpg")
        repo.setPlayerVisualizer(VisualizerStyle.Bars)
        repo.setUserThemes(listOf(mine))
        repo.resetAppearance()
        val s = repo.settings.first()
        assertEquals(AccentChoice.Neutral, s.accent)
        assertNull(s.accentColor)
        assertNull(s.accentGradient)
        assertEquals(BackdropStyle(), s.backdrop)
        assertNull(s.wallpaperFile)
        assertEquals(VisualizerStyle.Off, s.playerVisualizer)
        assertEquals(listOf(mine), s.userThemes)
        val look = ThemeLook(s.accentColor ?: s.accent.argb.toInt(), s.accentGradient, s.backdrop, s.wallpaperFile)
        assertEquals(ThemePresets.STANDARD_ID, ThemePresets.active(ThemePresets.tiles(s.userThemes), look)?.id)
    }

    @Test
    fun applyThemeWritesItsPictureCopyOnlyWhenGiven() = withRepo { repo ->
        repo.setBackdrop(BackdropStyle(kind = BackdropKind.Image), "wallpaper-1.jpg")
        val ocean = ThemePresets.builtIn.first { it.id.endsWith("ocean") }
        repo.applyTheme(ocean, ThemePresets.backdropFor(ocean, repo.settings.first().backdrop))
        assertEquals("wallpaper-1.jpg", repo.settings.first().wallpaperFile)
        assertEquals(BackdropKind.Gradient, repo.settings.first().backdrop.kind)
        val photo = ThemePreset(id = "user:1", name = "P", accent = 1, backdrop = BackdropStyle(kind = BackdropKind.Image), image = "theme-user1.jpg")
        val copy = ThemeImages.wallpaperNameFrom("theme-user1.jpg", 5L)
        repo.applyTheme(photo, photo.backdrop, copy)
        val s = repo.settings.first()
        assertEquals(copy, s.wallpaperFile)
        assertTrue(ThemePresets.matches(photo, ThemeLook(s.accentColor ?: s.accent.argb.toInt(), s.accentGradient, s.backdrop, s.wallpaperFile)))
    }
}
