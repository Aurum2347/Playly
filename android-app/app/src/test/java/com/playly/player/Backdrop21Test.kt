package com.playly.player

import com.playly.player.data.settings.AccentGradient
import com.playly.player.data.settings.BackdropKind
import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.data.settings.WallpaperDim
import com.playly.player.ui.screens.backdrop.BackdropDraft
import com.playly.player.ui.screens.backdrop.BackdropDraftRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Playly Android 2.1, stage 7: the background editor's maths, storage and migration. */
class Backdrop21Test {
    private val eps = 1e-3f

    @Test
    fun centredPictureCoversTheScreenAndOverflowsEvenly() {
        // 1000×1000 into 500×1000: scaled ×1 to 1000×1000, 250 px over each side.
        val p = BackdropRules.place(1000f, 1000f, 500f, 1000f, 1f, 0f, 0f)
        assertEquals(1000f, p.width, eps)
        assertEquals(1000f, p.height, eps)
        assertEquals(-250f, p.left, eps)
        assertEquals(0f, p.top, eps)
    }

    @Test
    fun offsetsShowTheEdgesAndNeverPastThem() {
        val left = BackdropRules.place(1000f, 1000f, 500f, 1000f, 1f, -1f, 0f)
        assertEquals(0f, left.left, eps)
        val right = BackdropRules.place(1000f, 1000f, 500f, 1000f, 1f, 1f, 0f)
        assertEquals(500f - right.width, right.left, eps)
        // Out-of-range values are clamped: same as the edge.
        val beyond = BackdropRules.place(1000f, 1000f, 500f, 1000f, 1f, 5f, 0f)
        assertEquals(right.left, beyond.left, eps)
    }

    @Test
    fun scaleIsClampedToOneToFour() {
        val small = BackdropRules.place(100f, 100f, 100f, 100f, 0.2f, 0f, 0f)
        assertEquals(100f, small.width, eps)
        val big = BackdropRules.place(100f, 100f, 100f, 100f, 10f, 0f, 0f)
        assertEquals(400f, big.width, eps)
        assertEquals(BackdropRules.MAX_SCALE, BackdropRules.zoom(BackdropStyle(scale = 3f), 2f).scale, eps)
        assertEquals(1f, BackdropRules.zoom(BackdropStyle(scale = 1.2f), 0.5f).scale, eps)
        assertEquals(1.2f, BackdropRules.zoom(BackdropStyle(scale = 1.2f), Float.NaN).scale, eps)
    }

    @Test
    fun dragMovesThePictureWithTheFingerAndClamps() {
        val start = BackdropStyle(kind = BackdropKind.Image)
        // 500 px of overflow; a 125 px drag to the right shows more of the left: offset -0.5.
        val moved = BackdropRules.pan(start, 125f, 0f, 1000f, 1000f, 500f, 1000f)
        assertEquals(-0.5f, moved.offsetX, eps)
        val p = BackdropRules.place(1000f, 1000f, 500f, 1000f, 1f, moved.offsetX, 0f)
        assertEquals(-250f + 125f, p.left, eps)
        // No vertical overflow: vertical drags do nothing.
        assertEquals(0f, moved.offsetY, eps)
        val far = BackdropRules.pan(start, 10_000f, 0f, 1000f, 1000f, 500f, 1000f)
        assertEquals(-1f, far.offsetX, eps)
    }

    @Test
    fun nudgeStepsAndClamps() {
        val s = BackdropRules.nudge(BackdropStyle(offsetX = 0.9f), BackdropRules.OFFSET_STEP, -BackdropRules.OFFSET_STEP)
        assertEquals(1f, s.offsetX, eps)
        assertEquals(-0.2f, s.offsetY, eps)
    }

    @Test
    fun colorMatrixIsNullWhenUnchangedAndKeepsGreyAtZeroSaturation() {
        assertNull(BackdropRules.colorMatrix(1f, 1f))
        val grey = BackdropRules.colorMatrix(1f, 0f)!!
        assertEquals(20, grey.size)
        // Every output channel is the same luminance mix.
        assertEquals(grey[0], grey[5], eps)
        assertEquals(grey[1], grey[11], eps)
        assertEquals(1f, grey[0] + grey[1] + grey[2], 0.01f)
        val red = BackdropRules.applyMatrix(0xFFFF0000.toInt(), grey)
        val r = (red shr 16) and 0xFF
        val g = (red shr 8) and 0xFF
        assertEquals(r, g)
        assertEquals(0xFF, (red ushr 24) and 0xFF)
    }

    @Test
    fun brightnessScalesChannelsAndClampsTo255() {
        val m = BackdropRules.colorMatrix(0.5f, 1f)!!
        val c = BackdropRules.applyMatrix(0xFF808080.toInt(), m)
        assertEquals(0x40, c and 0xFF)
        val bright = BackdropRules.applyMatrix(0xFFF0F0F0.toInt(), BackdropRules.colorMatrix(1.7f, 1f))
        assertEquals(0xFF, bright and 0xFF)
        assertEquals(0xFF123456.toInt(), BackdropRules.applyMatrix(0xFF123456.toInt(), null))
    }

    @Test
    fun vignetteParams() {
        assertNull(BackdropRules.vignette(0f, 0.5f, 0.5f))
        val v = BackdropRules.vignette(0.6f, 0.5f, 0.5f)!!
        assertEquals(0.6f, v.alpha, eps)
        assertTrue(v.start < v.end)
        assertTrue(v.start >= 0f)
        // A bigger vignette reaches further in; a softer one fades over a wider band.
        val bigger = BackdropRules.vignette(0.6f, 1f, 0.5f)!!
        assertTrue(bigger.start < v.start)
        val softer = BackdropRules.vignette(0.6f, 0.5f, 1f)!!
        assertTrue(softer.end - softer.start > v.end - v.start)
        val hard = BackdropRules.vignette(2f, 0f, 0f)!!
        assertEquals(1f, hard.alpha, eps)
        assertTrue(hard.end > hard.start)
    }

    @Test
    fun styleRoundTripsAndClampsBrokenValues() {
        val style = BackdropStyle(
            kind = BackdropKind.Gradient, offsetX = 0.3f, scale = 2f, dim = 0.4f, blur = 0.5f, brightness = 1.2f,
            saturation = 0.8f, uiOpacity = 0.6f, vignette = 0.7f, gradient = AccentGradient(listOf(0xFF112233.toInt(), 0xFF445566.toInt()), 90f).encode(),
        )
        assertEquals(style, BackdropRules.decode(style.encode()))
        val wild = BackdropRules.decode("""{"kind":"Image","scale":9,"dim":3,"uiOpacity":0,"offsetX":-7,"gradient":"bad","future":1}""")!!
        assertEquals(BackdropRules.MAX_SCALE, wild.scale, eps)
        assertEquals(BackdropRules.MAX_DIM, wild.dim, eps)
        assertEquals(BackdropRules.MIN_UI_OPACITY, wild.uiOpacity, eps)
        assertEquals(-1f, wild.offsetX, eps)
        assertNull(wild.gradient)
        assertEquals(BackdropRules.DEFAULT_GRADIENT, wild.gradientValue)
        assertNull(BackdropRules.decode("not json"))
        assertNull(BackdropRules.decode(null))
        // An unknown kind falls back to the default.
        assertEquals(BackdropKind.None, BackdropRules.decode("""{"kind":"Hologram"}""")!!.kind)
    }

    @Test
    fun oldWallpaperKeysMigrate() {
        val old = BackdropRules.migrate(null, "wallpaper-1.jpg", "Strong")
        assertEquals(BackdropKind.Image, old.kind)
        assertEquals(WallpaperDim.Strong.alpha, old.dim, eps)
        // Old wallpapers keep their solid panels and no vignette.
        assertEquals(1f, old.uiOpacity, eps)
        assertEquals(0f, old.vignette, eps)
        assertEquals(WallpaperDim.Medium.alpha, BackdropRules.migrate(null, "w.jpg", null).dim, eps)
        assertEquals(BackdropKind.None, BackdropRules.migrate(null, null, "Light").kind)
        // The new value wins over the old keys.
        val saved = BackdropStyle(kind = BackdropKind.Cover).encode()
        assertEquals(BackdropKind.Cover, BackdropRules.migrate(saved, "w.jpg", "Strong").kind)
        // A broken new value falls back to the old keys.
        assertEquals(BackdropKind.Image, BackdropRules.migrate("{oops", "w.jpg", "Light").kind)
    }

    @Test
    fun visibilityNeedsAPictureOnlyForImage() {
        assertFalse(BackdropRules.visible(BackdropStyle(kind = BackdropKind.Image), hasImage = false))
        assertTrue(BackdropRules.visible(BackdropStyle(kind = BackdropKind.Image), hasImage = true))
        assertTrue(BackdropRules.visible(BackdropStyle(kind = BackdropKind.Cover), hasImage = false))
        assertFalse(BackdropRules.visible(BackdropStyle(), hasImage = true))
    }

    @Test
    fun resetEffectsKeepsPositionAndColours() {
        val style = BackdropStyle(kind = BackdropKind.Cover, offsetX = 0.4f, dim = 0.9f, blur = 0f, solidColor = 0xFF010203.toInt())
        val reset = style.withDefaultEffects()
        assertEquals(0.4f, reset.offsetX, eps)
        assertEquals(0xFF010203.toInt(), reset.solidColor)
        assertEquals(BackdropRules.defaultsFor(BackdropKind.Cover).dim, reset.dim, eps)
        assertTrue(reset.blur > 0f)
    }

    @Test
    fun draftRules() {
        val none = BackdropDraft(BackdropStyle(), null)
        // Leaving "None" starts from that kind's own effects.
        val cover = BackdropDraftRules.withKind(none, BackdropKind.Cover)
        assertEquals(BackdropRules.defaultsFor(BackdropKind.Cover).saturation, cover.style.saturation, eps)
        // Between two kinds the effects stay.
        val custom = cover.copy(style = cover.style.copy(dim = 0.11f))
        assertEquals(0.11f, BackdropDraftRules.withKind(custom, BackdropKind.Gradient).style.dim, eps)
        val image = BackdropDraftRules.withImage(custom.copy(style = custom.style.copy(scale = 3f)), "w.jpg")
        assertEquals(BackdropKind.Image, image.style.kind)
        assertEquals(1f, image.style.scale, eps)
        assertEquals("w.jpg", image.file)
        val removed = BackdropDraftRules.withoutImage(image)
        assertEquals(BackdropKind.None, removed.style.kind)
        assertNull(removed.file)
        assertTrue(BackdropDraftRules.isDirty(none, image))
        assertFalse(BackdropDraftRules.isDirty(image, image.copy()))
        assertFalse(BackdropDraftRules.isDirty(null, image))
        assertNotNull(BackdropRules.defaultsFor(BackdropKind.Solid))
    }
}
