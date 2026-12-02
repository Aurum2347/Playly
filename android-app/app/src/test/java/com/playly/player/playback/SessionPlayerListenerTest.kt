package com.playly.player.playback

import androidx.media3.common.Player
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The session's listener wrapper must forward every Player.Listener callback itself: they are
 * all Java default methods, which Kotlin `by` delegation does not forward (2.3 S2: the session
 * then never heard isPlaying changes). Guards against a Media3 update adding callbacks too.
 */
class SessionPlayerListenerTest {
    @Test
    fun patchingListenerOverridesEveryCallback() {
        val patching = Class.forName("com.playly.player.playback.SessionPlayer\$Patching")
        val declared = patching.declaredMethods.map { it.name to it.parameterTypes.toList() }.toSet()
        val missing = Player.Listener::class.java.methods
            .filter { it.isDefault }
            .map { it.name to it.parameterTypes.toList() }
            .filterNot { it in declared }
        assertTrue("not forwarded: ${missing.map { it.first }}", missing.isEmpty())
    }
}
