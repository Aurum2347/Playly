package com.playly.player.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShadeQuirksTest {

    @Test
    fun hyperOsOrMiuiPropertyDropsButtons() {
        assertTrue(ShadeQuirks.noCustomButtons("Xiaomi", "Redmi", "", "OS1.0.18.0.TKTMIXM"))
        assertTrue(ShadeQuirks.noCustomButtons("SomeVendor", "x", "V14", null))
    }

    @Test
    fun xiaomiBrandsDropButtonsWithoutProperties() {
        assertTrue(ShadeQuirks.noCustomButtons("Xiaomi", "Redmi", null, null))
        assertTrue(ShadeQuirks.noCustomButtons(" XIAOMI ", null, null, null))
        assertTrue(ShadeQuirks.noCustomButtons("unknown", "POCO", "", ""))
    }

    @Test
    fun otherPhonesKeepButtons() {
        assertFalse(ShadeQuirks.noCustomButtons("Google", "google", null, null))
        assertFalse(ShadeQuirks.noCustomButtons("samsung", "samsung", "", "  "))
        assertFalse(ShadeQuirks.noCustomButtons(null, null, null, null))
    }
}
