package com.lean.reddittube.ui.main

import androidx.compose.material.icons.filled.Subscriptions
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lean.reddittube.data.RedditPost
import com.lean.reddittube.ui.main.components.MinimalButton
import com.lean.reddittube.ui.main.components.ThumbnailImage
import com.lean.reddittube.ui.tv.isTvMode
import com.lean.reddittube.utils.formatScore

/**
 * A still-image post in the player pager. No player is created for it; vertical swipes belong to
 * the pager. shortcut: no pinch-zoom and no save-to-gallery, add if images turn out to be common.
 */
@Composable
fun ImagePage(
    post: RedditPost,
    isActive: Boolean,
    onPreviousVideo: () -> Unit,
    onNextVideo: () -> Unit,
    onCommentClick: (RedditPost) -> Unit,
    isLiked: Boolean,
    onLike: (RedditPost) -> Unit,
    onHide: (RedditPost) -> Unit,
    onSubredditClick: (String) -> Unit,
    onBack: (() -> Unit)?,
    isSubscribed: Boolean = false,
    /** Null leaves the Subscribe row out of the TV panel. */
    onSubscribeToggle: ((String) -> Unit)? = null,
    isPinned: Boolean = false,
    onPinToggle: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val isTv = remember { isTvMode(context) }
    var showOverlay by remember { mutableStateOf(true) }
    val canvasFocus = remember { FocusRequester() }
    var showTvPanel by remember { mutableStateOf(false) }
    val okKey = remember { com.lean.reddittube.ui.tv.OkKeyTracker() }
    val inputMode = LocalInputModeManager.current
    // Same D-pad model as the video player: Up/Left and Down/Right change post, a long press on OK opens the panel
    LaunchedEffect(isActive, showOverlay, showTvPanel) {
        if (isTv && isActive && !showOverlay && !showTvPanel) {
            inputMode.requestInputMode(InputMode.Keyboard)
            canvasFocus.requestFocus()
        }
    }
    LaunchedEffect(isActive, showTvPanel) {
        if (isTv && isActive && !showTvPanel) {
            inputMode.requestInputMode(InputMode.Keyboard)
            canvasFocus.requestFocus()
        }
    }
    BackHandler(enabled = isTv && isActive && showOverlay && !showTvPanel) { showOverlay = false }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(canvasFocus)
                .focusable()
                .onKeyEvent { e ->
                    val isOk = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    if (isTv && isOk) {
                        val n = e.nativeKeyEvent
                        when (okKey.onKey(e.type == KeyEventType.KeyDown, n.repeatCount, n.isLongPress)) {
                            com.lean.reddittube.ui.tv.OkAction.OpenPanel -> showTvPanel = true
                            com.lean.reddittube.ui.tv.OkAction.Tap -> showOverlay = !showOverlay
                            com.lean.reddittube.ui.tv.OkAction.None -> {}
                        }
                        return@onKeyEvent true
                    }
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (e.key) {
                        Key.DirectionLeft, Key.DirectionUp, Key.PageUp, Key.ChannelUp, Key.MediaPrevious -> { onPreviousVideo(); true }
                        Key.DirectionRight, Key.DirectionDown, Key.PageDown, Key.ChannelDown, Key.MediaNext -> { onNextVideo(); true }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { showOverlay = !showOverlay; true }
                        else -> false
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onTap = { showOverlay = !showOverlay }) }
        ) {
            ThumbnailImage(
                url = post.imageUrl,
                contentDescription = post.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                fullSize = true
            )
        }

        if (showOverlay) {
            if (onBack != null) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(start = 16.dp, top = 8.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(post.title, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(
                    "r/${post.subreddit}  ·  ${formatScore(post.score)}",
                    color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
                    modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSubredditClick(post.subreddit) }
                )
                if (!isTv) Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MinimalButton(onClick = { onCommentClick(post) }, label = if (post.numComments > 0) formatScore(post.numComments) else "") {
                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Comments", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                    MinimalButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "https://reddit.com${post.permalink}")
                            }
                            context.startActivity(Intent.createChooser(intent, "Share link"))
                        },
                        label = ""
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                    MinimalButton(onClick = { onLike(post) }, label = "") {
                        Icon(if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = if (isLiked) "Liked" else "Like", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                    MinimalButton(onClick = { onHide(post) }, label = "") {
                        Icon(Icons.Default.VisibilityOff, contentDescription = "Hide post", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
        if (isTv && isActive && showTvPanel) {
            com.lean.reddittube.ui.tv.TvSideDialog({ showTvPanel = false }) {
                com.lean.reddittube.ui.tv.TvPlayerPanel(
                    items = listOfNotNull(
                        com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.ChatBubbleOutline, "Comments", if (post.numComments > 0) formatScore(post.numComments) else null, closeAfter = true) { onCommentClick(post) },
                        com.lean.reddittube.ui.tv.TvPanelItem(if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (isLiked) "Liked" else "Like") { onLike(post) },
                        onSubscribeToggle?.let { toggle ->
                            com.lean.reddittube.ui.tv.TvPanelItem(if (isSubscribed) Icons.Default.Check else Icons.Default.Add, if (isSubscribed) "Subscribed" else "Subscribe") { toggle(post.subreddit.lowercase()) }
                        },
                        com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.Subscriptions, "Open r/${post.subreddit}", closeAfter = true) { onSubredditClick(post.subreddit) },
                        com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.PushPin, if (isPinned) "Unpin from sidebar" else "Pin to sidebar") { onPinToggle(post.subreddit) },
                        com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.VisibilityOff, "Hide post", closeAfter = true) { onHide(post) }
                    ),
                    onClose = { showTvPanel = false }
                )
            }
        }
    }
}
