package com.playly.player.widget

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.KeyEvent

/**
 * Widget buttons (fix round stage 6.4). Each button is a PendingIntent that starts
 * PlaybackService directly as a foreground service (widget taps are exempt from the background
 * start limits), so it works with the app process gone; the service turns the command into a
 * media button event for its own session, which also resumes the saved queue on "play".
 */
enum class WidgetCommand(val action: String, val requestCode: Int) {
    PREVIOUS("com.playly.player.widget.PREVIOUS", 11),
    PLAY("com.playly.player.widget.PLAY", 12),
    PAUSE("com.playly.player.widget.PAUSE", 13),
    NEXT("com.playly.player.widget.NEXT", 14);

    /** The media key the session receives. Explicit play / pause: no double-tap detection. */
    val keyCode: Int
        get() = when (this) {
            PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
        }

    /** Skips need a queue; with none loaded yet they wait for the restored one. */
    val isSkip: Boolean get() = this == PREVIOUS || this == NEXT

    /** Only "play" brings the service to the foreground through playback itself. */
    val startsPlayback: Boolean get() = this == PLAY

    companion object {
        fun fromAction(action: String?): WidgetCommand? = entries.firstOrNull { it.action == action }

        /** The middle button: pause while playing, otherwise play (from a dead process: resume). */
        fun toggle(playing: Boolean): WidgetCommand = if (playing) PAUSE else PLAY

        /** The service class; by name, so the widget package does not depend on playback internals. */
        const val SERVICE_CLASS = "com.playly.player.playback.PlaybackService"

        fun pendingIntent(context: Context, command: WidgetCommand): PendingIntent = PendingIntent.getForegroundService(
            context,
            command.requestCode,
            Intent(command.action).setComponent(ComponentName(context.packageName, SERVICE_CLASS)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** What the service hands to Media3: the same intent a headset button would bring. */
        fun mediaButtonIntent(context: Context, command: WidgetCommand): Intent =
            Intent(Intent.ACTION_MEDIA_BUTTON)
                .setComponent(ComponentName(context.packageName, SERVICE_CLASS))
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, command.keyCode))
    }
}
