package com.lean.reddittube.ui.tv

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
 * The TV player's controls: a column on the left like the home rail, opened by a long press on OK.
 * It opens with no row focused, so the key still held from the long press cannot pick anything. Up and Down
 * still change video ([onPrevious], [onNext]); a fresh OK press enters the rows, then Up and Down move
 * between them and OK picks. Right or Back closes it.
 */
@Composable
fun TvPlayerPanel(items: List<TvPanelItem>, onClose: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier) {
    val holder = remember { FocusRequester() }
    val rows = remember(items.size) { List(items.size) { FocusRequester() } }
    var rowFocused by remember { mutableStateOf(false) } // a row has focus: it handles Up, Down and OK itself
    var okPressed by remember { mutableStateOf(false) } // a fresh OK down seen, so the long press' own key up is ignored
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(Unit) {
        inputMode.requestInputMode(InputMode.Keyboard)
        withFrameNanos { } // focus targets are not in the focus tree until the panel has laid out
        holder.requestFocus()
    }
    BackHandler(onBack = onClose)
    Column(
        modifier
            .fillMaxHeight()
            .width(300.dp)
            .background(SurfaceBar.copy(alpha = 0.96f))
            .focusRequester(holder)
            .onFocusChanged { rowFocused = it.hasFocus && !it.isFocused }
            .focusable()
            .onPreviewKeyEvent { e ->
                val down = e.type == KeyEventType.KeyDown
                when {
                    down && e.key == Key.DirectionRight -> { onClose(); true }
                    rowFocused -> false
                    // Nothing is picked until a row is focused: Up and Down change video, a fresh OK enters the list
                    down && e.key == Key.DirectionDown -> { onNext(); true }
                    down && e.key == Key.DirectionUp -> { onPrevious(); true }
                    e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter -> {
                        val n = e.nativeKeyEvent
                        if (down) { if (n.repeatCount == 0 && !n.isLongPress) okPressed = true }
                        else if (okPressed) { okPressed = false; rows.firstOrNull()?.requestFocus() }
                        true
                    }
                    else -> true
                }
            }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 16.dp)
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
    ) {
        // Nothing is focused yet: say how to get into the list (Up and Down change video here)
        if (!rowFocused) {
            Text(
                "Press OK to choose an option\nUp / Down: previous / next video",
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
