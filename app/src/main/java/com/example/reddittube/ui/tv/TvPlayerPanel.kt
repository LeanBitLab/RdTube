package com.lean.reddittube.ui.tv

import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lean.reddittube.theme.SurfaceBar
import com.lean.reddittube.theme.TextSecondary

/** One row of the player panel. [value] shows the current state of a toggle or choice on the right. */
class TvPanelItem(
    val icon: ImageVector,
    val label: String,
    val value: String? = null,
    /** Close the panel after the click (for items that open another screen). */
    val closeAfter: Boolean = false,
    val onClick: () -> Unit
)

/**
 * The TV player's controls: a column on the left like the home rail. On a video it opens with a row focused;
 * on an image (long press on OK) no row is focused, so the key still held cannot pick anything. Down focuses
 * the first row and Up the last one, then Up and Down move between rows and OK picks. Right or Back closes it.
 */
@Composable
fun TvPlayerPanel(
    items: List<TvPanelItem>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** Row that starts focused; null after a long press, whose held OK must not pick one. */
    initialRow: Int? = null
) {
    val holder = remember { FocusRequester() }
    val rows = remember(items.size) { List(items.size) { FocusRequester() } }
    var rowFocused by remember { mutableStateOf(false) } // a row has focus: it handles Up, Down and OK itself
    val inputMode = LocalInputModeManager.current
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) {
        inputMode.requestInputMode(InputMode.Keyboard)
        withFrameNanos { } // focus targets are not in the focus tree until the panel has laid out
        if (initialRow != null) rows.getOrNull(initialRow)?.requestFocus() else holder.requestFocus()
    }
    BackHandler(onBack = onClose)
    Column(
        modifier
            .fillMaxHeight()
            .width(300.dp)
            .background(SurfaceBar.copy(alpha = 0.96f))
            .closeOnBack(onClose)
            .focusRequester(holder)
            .onFocusChanged { rowFocused = it.hasFocus && !it.isFocused }
            .focusable()
            .onPreviewKeyEvent { e ->
                val down = e.type == KeyEventType.KeyDown
                when {
                    down && e.key == Key.DirectionRight -> { onClose(); true }
                    // Moved here, not left to the default, so Up on the first row and Down on the last stay in the panel
                    rowFocused && down && (e.key == Key.DirectionUp || e.key == Key.DirectionDown) -> {
                        focusManager.moveFocus(if (e.key == Key.DirectionUp) FocusDirection.Up else FocusDirection.Down); true
                    }
                    rowFocused -> false
                    // Nothing is picked until a row is focused, so the OK still held from the long press is ignored
                    down && e.key == Key.DirectionDown -> { rows.firstOrNull()?.requestFocus(); true }
                    down && e.key == Key.DirectionUp -> { rows.lastOrNull()?.requestFocus(); true }
                    else -> true
                }
            }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 16.dp)
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
    ) {
        // Nothing is focused yet: say how to get into the list
        if (!rowFocused) {
            Text(
                "Press Up or Down to choose an option",
                color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        items.forEachIndexed { i, item ->
            var focused by remember { mutableStateOf(false) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .focusRequester(rows[i])
                    .onFocusChanged { focused = it.isFocused }
                    .clip(RoundedCornerShape(14.dp))
                    .then(if (focused) Modifier.border(BorderStroke(2.dp, Color.White), RoundedCornerShape(14.dp)) else Modifier)
                    .background(if (focused) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable {
                        item.onClick()
                        if (item.closeAfter) onClose()
                    }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(item.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(14.dp))
                Text(item.label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
                if (item.value != null) Text(item.value, color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Closes a panel on Back. Before Android 13 (most TVs) Back arrives as a key, and Compose's focus system
 * takes it to step out of the focused row, so a BackHandler never sees it. Escape takes the same path.
 */
fun Modifier.closeOnBack(onClose: () -> Unit): Modifier = onPreviewKeyEvent { e ->
    val back = e.key == Key.Back || e.key == Key.Escape
    // Acts on release, so the key up does not reach the screen behind
    if (back && e.type == KeyEventType.KeyUp) onClose()
    back
}

/** A full-screen window that holds a side column, so covered content cannot take the focus. Back closes it. */
@Composable
fun TvSideDialog(onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), Alignment.CenterStart) { content() }
    }
}
