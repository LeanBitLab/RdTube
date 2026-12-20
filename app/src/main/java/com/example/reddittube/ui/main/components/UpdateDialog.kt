package com.lean.reddittube.ui.main.components

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lean.reddittube.theme.TextPrimary
import com.lean.reddittube.theme.TextSecondary
import com.lean.reddittube.ui.tv.isTvMode
import com.lean.reddittube.utils.AppUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Runs the once-a-day check at launch and shows the update prompt when a newer release exists. */
@Composable
fun AutoUpdateCheck() {
    val context = LocalContext.current
    var info by remember { mutableStateOf<AppUpdater.UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        if (AppUpdater.autoCheckDue(context)) info = runCatching { AppUpdater.check(context) }.getOrNull()
    }
    info?.let { UpdateDialog(it, onClose = { info = null }) }
}

@Composable
fun UpdateDialog(info: AppUpdater.UpdateInfo, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Float?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val firstFocus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    val tv = remember { isTvMode(context) }
    LaunchedEffect(Unit) {
        if (tv) {
            inputMode.requestInputMode(InputMode.Keyboard)
            withFrameNanos { }
            firstFocus.requestFocus()
        }
    }
    fun start() {
        progress = 0f
        job = scope.launch {
            try {
                val file = AppUpdater.download(context, info) { progress = it }
                AppUpdater.install(context, file)
                onClose()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "Download failed. Check your connection and try again.", Toast.LENGTH_LONG).show()
                progress = null
            }
        }
    }
    AlertDialog(
        onDismissRequest = { job?.cancel(); onClose() },
        icon = { Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = TextPrimary) },
        title = { Text("RdTube ${info.version} is available", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val p = progress
                if (p == null) {
                    Text(info.notes.ifBlank { "A new version is ready." }, color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                } else {
                    Text("Downloading... ${(p * 100).toInt()}%", color = TextSecondary, fontSize = 13.sp)
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth(), color = Color.White)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (progress == null) start() },
                enabled = progress == null,
                modifier = Modifier.focusRequester(firstFocus).focusRing()
            ) { Text("Download & Install", color = TextPrimary, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(modifier = Modifier.focusRing(), onClick = { job?.cancel(); onClose() }) {
                Text(if (progress == null) "Later" else "Cancel", color = TextSecondary)
            }
        },
        containerColor = Color(0xFF181818),
        shape = RoundedCornerShape(18.dp)
    )
}
