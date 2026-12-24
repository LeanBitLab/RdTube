package com.lean.reddittube.ui.tv

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lean.reddittube.BuildConfig
import com.lean.reddittube.theme.SurfaceRaised
import com.lean.reddittube.utils.RedditOAuthHelper
import com.lean.reddittube.utils.TvPairing
import com.lean.reddittube.theme.TextMuted
import com.lean.reddittube.theme.TextPrimary
import com.lean.reddittube.theme.TextSecondary
import com.lean.reddittube.ui.main.components.SupportDialog
import com.lean.reddittube.ui.main.components.clearThumbnailCache
import com.lean.reddittube.ui.main.components.clearThumbnailDiskCache

private enum class SettingsGroup(val label: String) {
    PLAYBACK("Playback"), FEED("Feed & Media"), ACCOUNT("Account"), STORAGE("Storage"), UPDATES("Updates"), ABOUT("About")
}

/**
 * Settings for a TV: categories on the left, large rows on the right, all driven by OK and the D-pad.
 * Uses the same preference keys as the phone's About page; API keys and links are left to the phone.
 */
@Composable
fun TvSettingsScreen(modifier: Modifier = Modifier) {
    var showSupport by remember { mutableStateOf(false) }
    if (showSupport) SupportDialog(onClose = { showSupport = false })
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, Context.MODE_PRIVATE) }
    var group by rememberSaveable { mutableStateOf(SettingsGroup.PLAYBACK) }
    val categoryFocus = remember { FocusRequester() }

    Row(modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 20.dp)) {
        Column(Modifier.width(260.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsGroup.entries.forEach { g ->
                Text(
                    g.label,
                    color = if (g == group) Color.White else TextSecondary,
                    fontSize = 18.sp,
                    fontWeight = if (g == group) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (g == group) Modifier.focusRequester(categoryFocus) else Modifier)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (g == group) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                        // Like the rail: moving the focus onto a category opens it
                        .onFocusChanged { if (it.isFocused) group = g }
                        .clickable { group = g }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
        }
        Column(
            Modifier.weight(1f).fillMaxHeight().onPreviewKeyEvent {
                // The focus search skips the category list from a lower row, so send Left there directly
                if (it.key == Key.DirectionLeft && it.type == KeyEventType.KeyDown) categoryFocus.requestFocus() else false
            }.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (group) {
                SettingsGroup.PLAYBACK -> {
                    ToggleRow(prefs, "pref_default_unmuted", true, "Default Audio Unmuted", "Start video playback with sound unmuted")
                    ToggleRow(prefs, "pref_auto_mute_nsfw", true, "Auto-Mute NSFW Videos", "Start 18+ videos muted")
                    ToggleRow(prefs, "loop_video", true, "Default Video Looping", "Replay videos continuously")
                    ToggleRow(prefs, "auto_next", false, "Auto-Next Video", "Advance to the next video when one ends")
                }
                SettingsGroup.FEED -> {
                    var columns by remember { mutableStateOf(prefs.getInt(PREF_TV_COLUMNS, DEFAULT_TV_COLUMNS)) }
                    ChoiceRow("Grid Columns", "Videos per row on the home screen", columns.toString()) {
                        columns = if (columns >= 6) 3 else columns + 1
                        prefs.edit().putInt(PREF_TV_COLUMNS, columns).apply()
                    }
                    ChoiceStringRow(prefs, "pref_thumbnail_quality", "High", listOf("High", "Balanced", "Data Saver"),
                        "Thumbnail Resolution", "Quality of video previews", onChange = { clearThumbnailCache() })
                    ChoiceStringRow(prefs, com.lean.reddittube.data.MediaMode.PREF, com.lean.reddittube.data.MediaMode.GIFS, com.lean.reddittube.data.MediaMode.options,
                        "Media Types", "Videos, GIFs & videos, or all including still images (applies as feeds refresh)")
                    ChoiceStringRow(prefs, "pref_prefetch_depth", "Balanced (10)", listOf("Lite (5)", "Balanced (10)", "Max (20)"),
                        "Feed Prefetch Depth", "How early the next page of posts loads as you near the end of the feed")
                    ToggleRow(prefs, "pref_unrestricted_nsfw", true, "Unrestricted Content", "Allow unrestricted media in feeds")
                }
                SettingsGroup.ACCOUNT -> AccountRows(prefs)
                SettingsGroup.STORAGE -> SettingRow("Clear Thumbnail Cache", "Free the preview images kept in memory and on storage", null) {
                    clearThumbnailCache()
                    clearThumbnailDiskCache(context)
                    Toast.makeText(context, "Thumbnail cache cleared", Toast.LENGTH_SHORT).show()
                }
                SettingsGroup.UPDATES -> UpdateRows(prefs)
                SettingsGroup.ABOUT -> {
                    SettingRow("Version", "RdTube", "v${BuildConfig.VERSION_NAME}") {}
                    SettingRow("Source", "github.com/LeanBitLab/RdTube", null) {}
                    SettingRow("Support RdTube", "Scan a code with your phone to sponsor development", null) { showSupport = true }
                }
            }
            Spacer(Modifier.padding(bottom = 12.dp))
        }
    }
}

@Composable
private fun UpdateRows(prefs: android.content.SharedPreferences) {
    val context = LocalContext.current
    val available by com.lean.reddittube.utils.AppUpdater.available.collectAsState()
    var checking by remember { mutableStateOf(false) }
    var showUpdate by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val update = available
    if (update != null && showUpdate) com.lean.reddittube.ui.main.components.UpdateDialog(update, onClose = { showUpdate = false })
    if (update != null) SettingRow("Update available", "RdTube ${update.version} is ready to install", "Install") { showUpdate = true }
    SettingRow("Check for Updates", "Look for a newer version now", if (checking) "Checking..." else "v${BuildConfig.VERSION_NAME}") {
        if (checking) return@SettingRow
        checking = true
        scope.launch {
            try {
                val found = com.lean.reddittube.utils.AppUpdater.check(context)
                if (found == null) Toast.makeText(context, "You are on the latest version", Toast.LENGTH_SHORT).show() else showUpdate = true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "Could not check for updates", Toast.LENGTH_SHORT).show()
            }
            checking = false
        }
    }
    ToggleRow(prefs, com.lean.reddittube.utils.AppUpdater.PREF_AUTO, true, "Auto-Check for Updates", "Look for a new version when the app starts")
    ChoiceStringRow(prefs, com.lean.reddittube.utils.AppUpdater.PREF_FREQUENCY, com.lean.reddittube.utils.AppUpdater.DEFAULT_FREQUENCY,
        com.lean.reddittube.utils.AppUpdater.frequencies, "Check Frequency", "How often the automatic check runs")
}

@Composable
private fun ToggleRow(prefs: android.content.SharedPreferences, key: String, default: Boolean, title: String, subtitle: String) {
    var checked by remember { mutableStateOf(prefs.getBoolean(key, default)) }
    val state = Modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(checked) }
    SettingRow(title, subtitle, null, modifier = state, trailing = {
        // The row handles OK, so the switch only shows the state
        Switch(
            checked = checked, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black, checkedTrackColor = Color.White,
                uncheckedThumbColor = Color(0xFFC0C0C0), uncheckedTrackColor = Color(0xFF262626), uncheckedBorderColor = Color.Transparent
            )
        )
    }) {
        checked = !checked
        prefs.edit().putBoolean(key, checked).apply()
    }
}

@Composable
private fun ChoiceStringRow(
    prefs: android.content.SharedPreferences, key: String, default: String, options: List<String>,
    title: String, subtitle: String, onChange: () -> Unit = {}
) {
    var value by remember { mutableStateOf(prefs.getString(key, default) ?: default) }
    ChoiceRow(title, subtitle, value) {
        value = options[(options.indexOf(value) + 1) % options.size]
        prefs.edit().putString(key, value).apply()
        onChange()
    }
}

/** A row whose value cycles to the next option on OK. */
@Composable
private fun ChoiceRow(title: String, subtitle: String, value: String, onCycle: () -> Unit) =
    SettingRow(title, subtitle, value, onClick = onCycle)

@Composable
private fun SettingRow(
    title: String, subtitle: String, value: String?,
    trailing: @Composable (() -> Unit)? = null, modifier: Modifier = Modifier, onClick: () -> Unit
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceRaised)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextMuted, fontSize = 13.sp)
        }
        if (value != null) Text(value, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        trailing?.invoke()
    }
}

@Composable
private fun AccountRows(prefs: android.content.SharedPreferences) {
    val context = LocalContext.current
    var loggedIn by remember { mutableStateOf(RedditOAuthHelper.isLoggedIn(context)) }
    var username by remember { mutableStateOf(RedditOAuthHelper.getUsername(context)) }
    // The browser login finishes in MainActivity after this screen is already showing
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            loggedIn = RedditOAuthHelper.isLoggedIn(context)
            username = RedditOAuthHelper.getUsername(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    SettingRow(
        "Reddit Account", "Unlocks unrestricted subreddits and media",
        if (loggedIn) "u/${username ?: "User"}" else "Not connected"
    ) {}
    var pairing by remember { mutableStateOf(false) }
    var loginRowPressed by remember { mutableStateOf(false) }
    SettingRow("Pair with Phone", "Send the login from RdTube on your phone, no typing needed", null) { loginRowPressed = false; pairing = true }
    if (pairing) PairingDialog(onDone = { pairing = false })
    // The row that was pressed is gone after a login or logout: give the focus to the one in its place.
    // Not after pairing: "Pair with Phone" is still there, and the focus must not land on "Log Out".
    val loginRow = remember { FocusRequester() }
    LaunchedEffect(loggedIn) {
        if (!loginRowPressed) return@LaunchedEffect
        loginRowPressed = false
        withFrameNanos {}
        loginRow.requestFocus()
    }
    if (loggedIn) {
        SettingRow("Log Out", "Remove this Reddit account from the app", null, modifier = Modifier.focusRequester(loginRow)) {
            loginRowPressed = true
            RedditOAuthHelper.logout(context)
            Toast.makeText(context, "Logged out from Reddit", Toast.LENGTH_SHORT).show()
        }
    } else {
        SettingRow("Log In", "Opens the browser to sign in to Reddit", null, modifier = Modifier.focusRequester(loginRow)) {
            loginRowPressed = true
            try {
                RedditOAuthHelper.launchLogin(context)
            } catch (e: android.content.ActivityNotFoundException) {
                Toast.makeText(context, "This TV has no browser to sign in with", Toast.LENGTH_LONG).show()
            }
        }
    }
}

/** Shows a QR code for the phone's camera and waits for the phone to send its Reddit login. */
@Composable
private fun PairingDialog(onDone: () -> Unit) {
    val context = LocalContext.current
    val onDoneNow by rememberUpdatedState(onDone)
    val ip = remember { TvPairing.localIpv4() }
    // The server and its key live only while the dialog is open
    var qr by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    DisposableEffect(Unit) {
        val key = TvPairing.newKey()
        val server = if (ip == null) null else TvPairing.Server(key) { token, user ->
            RedditOAuthHelper.saveSession(context, token, user)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                Toast.makeText(context, "Connected as u/${user.ifBlank { "User" }}", Toast.LENGTH_LONG).show()
                onDoneNow()
            }
        }
        if (server != null) {
            qr = qrBitmap(TvPairing.link(ip!!, server.port, key)).asImageBitmap()
            server.start()
        }
        onDispose { server?.close() }
    }
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).background(SurfaceRaised).padding(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            qr?.let {
                Image(it, contentDescription = "Pairing QR code", filterQuality = androidx.compose.ui.graphics.FilterQuality.None, modifier = Modifier.size(260.dp))
                Spacer(Modifier.width(28.dp))
            }
            Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Pair with your phone", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                if (ip == null) {
                    Text("Connect this TV to Wi-Fi or Ethernet first.", color = TextSecondary, fontSize = 15.sp)
                } else {
                    Text("1. Log in to Reddit in RdTube on your phone.", color = TextSecondary, fontSize = 15.sp)
                    Text("2. Scan this code with the phone's camera and open the link.", color = TextSecondary, fontSize = 15.sp)
                    Text("3. Tap Send. The phone must be on the same Wi-Fi.", color = TextSecondary, fontSize = 15.sp)
                    Text("Waiting for the phone... Press Back to cancel.", color = TextMuted, fontSize = 13.sp)
                }
            }
        }
    }
}

internal fun qrBitmap(text: String, size: Int = 520): android.graphics.Bitmap {
    val matrix = TvPairing.qrMatrix(text, size)
    val pixels = IntArray(size * size) { i -> if (matrix[i % size, i / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
    return android.graphics.Bitmap.createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888)
}
