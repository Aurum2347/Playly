package com.playly.player

import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.data.settings.ParticleField
import com.playly.player.data.settings.ParticleKind
import com.playly.player.data.settings.ParticleRules
import com.playly.player.data.settings.ThemePresets
import com.playly.player.data.settings.withParticlesOf
import com.playly.player.ui.backdrop.ParticleSprites
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.2 S4: particle blur and darkening, own particle pictures. */
class ParticlesS4Test {
    private fun name(i: Int) = "0000000$i-1111-2222-3333-444455556666.png"

    @Test
    fun oldJsonGetsDefaults() {
        val style = BackdropRules.decode("""{"particles":"Snow","particleDensity":0.7,"someFutureField":3}""")!!
        assertEquals(ParticleKind.Snow, style.particles)
        assertEquals(0f, style.particleBlur, 0f)
        assertEquals(0f, style.particleDim, 0f)
        assertTrue(style.particleImages.isEmpty())
        assertFalse(style.particleTint)
    }

    @Test
    fun newFieldsRoundTrip() {
        val style = BackdropStyle(
            particles = ParticleKind.Custom, particleBlur = 0.4f, particleDim = 0.3f,
            particleImages = listOf(name(1), name(2)), particleTint = true,
        )
        assertEquals(style, BackdropRules.decode(style.encode()))
    }

    @Test
    fun brokenValuesAreClampedAndBadNamesDropped() {
        val style = BackdropRules.decode(
            """{"particleBlur":5,"particleDim":-1,"particleImages":["../x.png","${name(1)}","${name(1)}","a.jpg"],"particles":"Lasers"}""",
        )!!
        assertEquals(1f, style.particleBlur, 0f)
        assertEquals(0f, style.particleDim, 0f)
        assertEquals(listOf(name(1)), style.particleImages)
        assertEquals(ParticleKind.None, style.particles)
    }

    @Test
    fun blurAndDimMapping() {
        assertEquals(0f, ParticleRules.blurDp(0f), 0f)
        assertEquals(ParticleRules.MAX_BLUR_DP, ParticleRules.blurDp(1f), 0f)
        assertEquals(8f, ParticleRules.blurDp(0.5f), 0.001f)
        assertEquals(ParticleRules.MAX_BLUR_DP, ParticleRules.blurDp(3f), 0f)
        assertEquals(0f, ParticleRules.blurDp(Float.NaN), 0f)
        assertEquals(1f, ParticleRules.brightness(0f), 0f)
        assertEquals(ParticleRules.MIN_BRIGHTNESS, ParticleRules.brightness(1f), 0.0001f)
    }

    @Test
    fun imageListRules() {
        val eight = (1..8).map(::name)
        assertEquals(8, ParticleRules.addImages(eight.take(6), eight.drop(6) + name(9)).size)
        assertEquals(0, ParticleRules.roomFor(eight))
        assertEquals(3, ParticleRules.roomFor(eight.take(5)))
        assertEquals(eight.take(7), ParticleRules.removeImage(eight, name(8)))
        assertEquals(eight, ParticleRules.addImages(eight, listOf(name(1))))
        assertTrue(ParticleRules.isImageName(name(3)))
        assertFalse(ParticleRules.isImageName("wallpaper-1.jpg"))
        assertFalse(ParticleRules.isImageName("../${name(3)}"))
    }

    @Test
    fun ownPicturesAreCappedAndSpread() {
        assertEquals(ParticleRules.CUSTOM_CAPACITY, ParticleRules.count(1f, ParticleKind.Custom))
        assertEquals(ParticleRules.count(1f), ParticleRules.count(1f, ParticleKind.Dots))
        val used = (0 until 24).map { ParticleRules.imageIndex(it, 3) }
        assertEquals(setOf(0, 1, 2), used.toSet())
        assertEquals(-1, ParticleRules.imageIndex(0, 0))
        val field = ParticleField().apply { reset(ParticleKind.Custom, 10) }
        repeat(200) { field.step(0.05f, 2f) }
        for (i in 0 until field.count) assertTrue(field.angle(i) in 0f..360f)
    }

    @Test
    fun themesAndKindChangesKeepParticleLook() {
        val current = BackdropStyle(particles = ParticleKind.Custom, particleBlur = 0.6f, particleImages = listOf(name(1)), particleTint = true)
        val theme = ThemePresets.fromCurrent("user:1", "Plain", 0xFF336699.toInt(), null, BackdropStyle())
        val applied = ThemePresets.backdropFor(theme, current)
        assertEquals(listOf(name(1)), applied.particleImages)
        assertEquals(0.6f, applied.particleBlur, 0f)
        assertTrue(BackdropStyle().withParticlesOf(current).particleTint)
    }

    @Test
    fun softSpriteFadesOut() {
        val sharp = ParticleSprites.soft(10f, 0f)
        val soft = ParticleSprites.soft(10f, 6f)
        val mid = ParticleSprites.HALF * 2 * ParticleSprites.HALF + ParticleSprites.HALF
        assertEquals(255, sharp[mid] ushr 24)
        assertTrue((soft[mid] ushr 24) > 100)
        assertEquals(0, soft[0] ushr 24)
        assertEquals(0xFFFFFF, soft[mid] and 0xFFFFFF)
        assertEquals(0, ParticleSprites.boxRadius(0f))
        assertEquals(15, ParticleSprites.padFor(6f))
    }

    @Test
    fun blurKeepsColourAndSpreadsAlpha() {
        val w = 9
        val px = IntArray(w * w).also { it[4 * w + 4] = 0xFFFF0000.toInt() }
        val padded = ParticleSprites.pad(px, w, w, 2)
        assertEquals(13 * 13, padded.size)
        val out = ParticleSprites.blur(padded, 13, 13, 1)
        val near = out[6 * 13 + 7]
        assertTrue((near ushr 24) > 0)
        assertEquals(0xFF0000, near and 0xFFFFFF)
        assertEquals(0, out[0])
    }
}
