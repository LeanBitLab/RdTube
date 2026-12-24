package com.lean.reddittube

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.lean.reddittube.theme.RdTubeTheme
import com.lean.reddittube.ui.tv.PREF_FORCE_TV
import com.lean.reddittube.ui.tv.isTvMode
import android.content.pm.ActivityInfo
import com.lean.reddittube.utils.RedditOAuthHelper
import com.lean.reddittube.utils.TvPairing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Debug builds: `am start --ez force_tv true|false` flips the TV layout on a phone
        if (BuildConfig.DEBUG && intent.hasExtra("force_tv")) {
            getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, MODE_PRIVATE).edit()
                .putBoolean(PREF_FORCE_TV, intent.getBooleanExtra("force_tv", false)).apply()
        }

        // A TV is always landscape; this also keeps the forced-TV layout landscape on a phone
        if (isTvMode(this)) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        enableEdgeToEdge()
        // app chrome is always dark, so force light (white) status/nav icons
        // regardless of system night mode — fixes invisible icons in system light mode
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        // A recreated activity replays the old callback intent, whose one-time code is already used
        // and reopening from Recents replays the link that first started the app
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromRecents) handleIntent(intent)

        setContent {
            RdTubeTheme(darkTheme = true, dynamicColor = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainNavigation()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uri: Uri = intent?.data ?: return
        if (uri.scheme == "rdtube" && uri.host == "pair") {
            handlePairLink(uri)
            return
        }
        val configuredUri = runCatching { Uri.parse(RedditOAuthHelper.getRedirectUri(this@MainActivity)) }.getOrNull()
        val isConfiguredMatch = configuredUri != null &&
            uri.scheme.equals(configuredUri.scheme, ignoreCase = true) &&
            (configuredUri.host == null || uri.host.equals(configuredUri.host, ignoreCase = true))

        if ((uri.scheme == "redreader" && uri.host == "rr_oauth_redir") ||
            (uri.scheme == "rdtube" && uri.host == "oauth") ||
            isConfiguredMatch
        ) {
            lifecycleScope.launch {
                val success = RedditOAuthHelper.handleOAuthCallback(this@MainActivity, uri)
                if (success) {
                    val user = RedditOAuthHelper.getUsername(this@MainActivity) ?: "Reddit User"
                    Toast.makeText(this@MainActivity, "Connected as $user! Unrestricted access enabled.", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this@MainActivity, "Reddit authentication failed.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** A TV shows a QR code with this link; the phone offers to send it the Reddit login. */
    private fun handlePairLink(uri: Uri) {
        val host = uri.getQueryParameter("h")
        val port = uri.getQueryParameter("p")?.toIntOrNull()
        val key = TvPairing.unhex(uri.getQueryParameter("k") ?: "")
        if (host == null || port == null || port !in 1024..65535 || key?.size != 16 || !TvPairing.isPrivateIpv4(host)) {
            Toast.makeText(this, "Invalid TV pairing code", Toast.LENGTH_SHORT).show()
            return
        }
        val token = RedditOAuthHelper.getRefreshToken(this)
        if (token == null) {
            Toast.makeText(this, "Log in to Reddit in RdTube first, then scan again", Toast.LENGTH_LONG).show()
            return
        }
        // The TV renews the login with the built-in Client ID, which Reddit refuses for a login made with another one
        if (RedditOAuthHelper.getClientId(this) != RedditOAuthHelper.DEFAULT_CLIENT_ID) {
            Toast.makeText(this, "Pairing needs a login without a custom Client ID. Turn off Overrides, log in again, then scan again.", Toast.LENGTH_LONG).show()
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Pair with TV")
            .setMessage("Send your Reddit login to the TV at $host?\n\nOnly continue if you just opened pairing on your own TV.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Send") { _, _ ->
                lifecycleScope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        TvPairing.send(host, port, key, token, RedditOAuthHelper.getUsername(this@MainActivity) ?: "")
                    }
                    Toast.makeText(this@MainActivity, if (ok) "TV connected" else "Could not reach the TV. Is it on the same Wi-Fi?", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    override fun onStart() {
        super.onStart()
        com.lean.reddittube.util.PerfTelemetryController.getInstance(this).isPaused = false
    }

    override fun onStop() {
        super.onStop()
        com.lean.reddittube.util.PerfTelemetryController.getInstance(this).isPaused = true
    }
}
