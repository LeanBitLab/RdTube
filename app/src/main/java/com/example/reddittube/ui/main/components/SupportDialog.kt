package com.lean.reddittube.ui.main.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import com.lean.reddittube.ui.tv.isTvMode
import com.lean.reddittube.ui.tv.qrBitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lean.reddittube.BuildConfig
import com.lean.reddittube.theme.TextPrimary
import com.lean.reddittube.theme.TextSecondary

private const val GITHUB_SPONSORS = "https://github.com/sponsors/LeanBitLab"
private const val OPEN_COLLECTIVE = "https://opencollective.com/leanbitlab-org"
private const val PREF_VERSION = "support_dialog_version"

/** Some devices stamp a fresh install a few ms apart; a real update comes well after the install. */
private const val UPDATE_GAP_MS = 60_000L

/** Due once per updated version: never on a fresh install. */
internal fun supportDialogDue(shownVersion: Int, currentVersion: Int, firstInstall: Long, lastUpdate: Long): Boolean =
    shownVersion != currentVersion && lastUpdate - firstInstall > UPDATE_GAP_MS

fun shouldShowSupportDialog(context: Context): Boolean {
    val prefs = context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, Context.MODE_PRIVATE)
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return supportDialogDue(
        prefs.getInt(PREF_VERSION, 0), BuildConfig.VERSION_CODE,
        info.firstInstallTime, info.lastUpdateTime
    )
}

/** White ring while D-pad focused; the default focus state layer is too faint on the dark dialog and on a Material Surface(onClick), which draws no ring of its own. */
internal fun Modifier.focusRing(radius: androidx.compose.ui.unit.Dp = 14.dp): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(BorderStroke(2.dp, Color.White), RoundedCornerShape(radius)) else Modifier)
}

@Composable
fun SupportDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val tv = isTvMode(context)
    val onDismiss = {
        context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, Context.MODE_PRIVATE).edit().putInt(PREF_VERSION, BuildConfig.VERSION_CODE).apply()
        onClose()
    }
    val firstFocus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(Unit) {
        // Clickables only take focus in keyboard input mode, and a dialog is a window of its own
        if (tv) {
            inputMode.requestInputMode(InputMode.Keyboard)
            withFrameNanos { } // the button is not in the focus tree until the dialog has laid out
            firstFocus.requestFocus()
        }
    }
    fun open(url: String) {
        // Some TVs have no browser installed
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: android.content.ActivityNotFoundException) {
            Toast.makeText(context, "No browser found", Toast.LENGTH_SHORT).show()
        }
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = { onDismiss() },
        icon = { Icon(Icons.Default.Favorite, contentDescription = null, tint = Color(0xFFE91E63)) },
        title = { Text("Support RdTube", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "RdTube is free, open-source and community funded, with no ads or tracking. If you enjoy it, please consider sponsoring.",
                    color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp
                )
                if (tv) {
                    // A TV often has no browser: scan with a phone instead
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        SupportQr("GitHub Sponsors", GITHUB_SPONSORS)
                        SupportQr("Open Collective", OPEN_COLLECTIVE)
                    }
                } else {
                    Button(
                        onClick = { open(GITHUB_SPONSORS) },
                        modifier = Modifier.fillMaxWidth().focusRing(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Favorite, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("GitHub Sponsors", fontWeight = FontWeight.SemiBold)
                    }
                    FilledTonalButton(
                        onClick = { open(OPEN_COLLECTIVE) },
                        modifier = Modifier.fillMaxWidth().focusRing(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.VolunteerActivism, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Collective", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRequester(firstFocus).focusRing()) { Text("Not now", color = TextPrimary, fontWeight = FontWeight.Bold) } },
        containerColor = Color(0xFF181818),
        shape = RoundedCornerShape(18.dp)
    )
}

@Composable
private fun SupportQr(label: String, url: String) {
    val qr = remember(url) { qrBitmap(url).asImageBitmap() }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // A phone in landscape (the forced TV layout) has far less height than a TV: shrink to fit the dialog
        val size = (LocalConfiguration.current.screenHeightDp - 360).coerceIn(56, 130).dp
        Image(qr, contentDescription = "$label QR code", modifier = Modifier.size(size))
        Text(label, color = TextSecondary, fontSize = 12.sp)
    }
}
