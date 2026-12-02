package com.playly.player

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.material3.SnackbarDuration
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.ui.SnackbarRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Playly Android 2.1, stages 4.5–4.6: soft motion tokens and toasts that replace each other as cards. */
class Motion4Test {
    private val full = PlaylyMotion(reduced = false)
    private val reduced = PlaylyMotion(reduced = true)

    @Test
    fun exitsAndTintsLandSoftly() {
        val exit = full.exit<Float>() as TweenSpec<Float>
        assertEquals(PlaylyMotion.Leave, exit.easing)
        // Eased at both ends: slow near 0 and near 1.
        assertTrue(exit.easing.transform(0.1f) < 0.1f)
        assertTrue(exit.easing.transform(0.9f) > 0.9f)
        val tint = full.tint<Float>() as TweenSpec<Float>
        assertEquals(PlaylyMotion.DURATION_MEDIUM, tint.durationMillis)
        assertEquals(PlaylyMotion.SineInOut, tint.easing)
        assertEquals(PlaylyMotion.DURATION_TONE, (full.tone<Float>() as TweenSpec<Float>).durationMillis)
        assertTrue((full.softSpring<Float>() as SpringSpec<Float>).dampingRatio >= 0.8f)
    }

    @Test
    fun reducedMotionKeepsShortFadesAndDropsMovement() {
        assertTrue(reduced.exit<Float>() is SnapSpec<Float>)
        assertTrue(reduced.softSpring<Float>() is SnapSpec<Float>)
        assertTrue(reduced.enter<Float>(delayMs = 90) is SnapSpec<Float>)
        val fade = reduced.fade<Float>(PlaylyMotion.DURATION_LONG, delayMs = 90) as TweenSpec<Float>
        assertEquals(PlaylyMotion.DURATION_SHORT, fade.durationMillis)
        assertEquals(0, fade.delay)
        assertEquals(PlaylyMotion.DURATION_SHORT, (reduced.tint<Float>() as TweenSpec<Float>).durationMillis)
        assertEquals(PlaylyMotion.DURATION_SHORT, (reduced.tone<Float>() as TweenSpec<Float>).durationMillis)
    }

    @Test
    fun newToastIsACardOfItsOwnBesideTheLeavingOne() {
        val old = StringBuilder("Saved")
        val new = StringBuilder("Saved") // equal text, still another toast
        assertEquals(listOf(old), SnackbarRules.onScreen(emptyList(), old))
        assertEquals(listOf(old), SnackbarRules.onScreen(listOf(old), old))
        val both = SnackbarRules.onScreen(listOf(old), new)
        assertEquals(2, both.size)
        assertTrue(both[0] === old && both[1] === new)
        assertEquals(listOf(old), SnackbarRules.onScreen(listOf(old), null))
    }

    @Test
    fun toastTimeoutsFollowMaterial() {
        assertEquals(4_000L, SnackbarRules.timeoutMs(SnackbarDuration.Short))
        assertEquals(10_000L, SnackbarRules.timeoutMs(SnackbarDuration.Long))
        assertEquals(Long.MAX_VALUE, SnackbarRules.timeoutMs(SnackbarDuration.Indefinite))
    }
}
