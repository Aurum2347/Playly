package com.playly.player

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import com.playly.player.core.i18n.AppLocale
import com.playly.player.playback.PlaybackCommands
import com.playly.player.ui.AppViewModel
import com.playly.player.ui.PlaylyRoot

class MainActivity : ComponentActivity() {
    /** The same instance PlaylyRoot gets from viewModel(): both use this activity's store. */
    private val appViewModel: AppViewModel by viewModels { AppViewModel.Factory }

    /** The UI language picked in Playly (or the one detected from the device) for this activity. */
    override fun attachBaseContext(newBase: Context) {
        // Android 13+: the system "App languages" page may have changed it while we were away.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) AppLocale.reload(newBase)
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // A recreated activity (rotation, process restore) already restored whether the player is open.
        if (savedInstanceState == null) handleIntent(intent)
        setContent { PlaylyRoot(appViewModel) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Tapping the media notification opens the full-screen player (spec §9); a `.playly` pack opens its import. */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        // Reopened from Recents, the original intent comes back: that is not a new tap.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        when (intent.action) {
            PlaybackCommands.ACTION_OPEN_PLAYER -> appViewModel.requestOpenPlayer()
            Intent.ACTION_VIEW, Intent.ACTION_SEND -> packUri(intent)?.let { uri ->
                (application as PlaylyApplication).container.packImporter.open(uri, intent.type)
            }
        }
    }

    /** VIEW carries the document as data, SEND as EXTRA_STREAM. */
    private fun packUri(intent: Intent): Uri? = when (intent.action) {
        Intent.ACTION_VIEW -> intent.data
        else -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
    }
}
