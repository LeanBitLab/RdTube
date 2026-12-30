package com.lean.reddittube.ui.main.components

import com.lean.reddittube.ui.tv.isTvMode
import com.lean.reddittube.ui.tv.closeOnBack
import com.lean.reddittube.ui.tv.TvSideDialog
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.foundation.focusable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lean.reddittube.data.RedditComment
import com.lean.reddittube.data.RedditPost
import com.lean.reddittube.theme.*
import com.lean.reddittube.ui.main.MainScreenViewModel
import com.lean.reddittube.utils.formatRelativeTime
import com.lean.reddittube.utils.formatScore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsBottomSheet(
    post: RedditPost,
    viewModel: MainScreenViewModel,
    onDismiss: () -> Unit
) {
    var comments by remember { mutableStateOf<List<RedditComment>?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(post.id, attempt) {
        isLoading = true
        error = null
        try {
            viewModel.fetchComments(post.subreddit, post.id).collectLatest { result ->
                comments = result
                isLoading = false
            }
        } catch (e: com.lean.reddittube.data.RedditError) {
            error = e.message
            isLoading = false
        }
    }

    val tv = isTvMode(LocalContext.current)
    val closeFocus = remember { FocusRequester() }
    val content: @Composable (Modifier) -> Unit = { columnModifier ->
        Column(modifier = columnModifier.padding(bottom = 16.dp)) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Top Comments",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        if (post.numComments > 0) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SurfacePill
                            ) {
                                Text(
                                    text = formatScore(post.numComments),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = post.title,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .focusRequester(closeFocus)
                        .focusRing(18.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(SurfaceRaised)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Close",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            HorizontalDivider(
                color = BorderSubtle,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )

            if (isLoading) {
                CommentSkeletonList()
            } else {
                val list = comments.orEmpty()
                if (list.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = error ?: "No comments available on this post.",
                                color = TextMuted,
                                fontSize = 14.sp
                            )
                            if (error != null) TextButton(onClick = { attempt++ }, modifier = Modifier.focusRing()) {
                                Text("Try Again", color = TextPrimary)
                            }
                        }
                    }
                } else {
                    val listState = rememberLazyListState()
                    val scope = rememberCoroutineScope()
                    var focusedKey by remember { mutableStateOf<Any?>(null) }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            // The D-pad jumps from row to row: a row taller than the list scrolls to its end first
                            .onPreviewKeyEvent { e ->
                                val down = e.key == Key.DirectionDown
                                if (e.type != KeyEventType.KeyDown || (!down && e.key != Key.DirectionUp)) return@onPreviewKeyEvent false
                                val info = listState.layoutInfo
                                val row = info.visibleItemsInfo.find { it.key == focusedKey } ?: return@onPreviewKeyEvent false
                                val by = tallRowScroll(row.offset, row.size, info.viewportStartOffset, info.viewportEndOffset, down)
                                if (by != 0) scope.launch { listState.animateScrollBy(by.toFloat()) }
                                by != 0
                            },
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(list, key = { comment -> "${comment.id}_${comment.createdUtc}" }) { comment ->
                            CommentRow(
                                comment = comment,
                                modifier = Modifier.onFocusChanged { if (it.isFocused) focusedKey = "${comment.id}_${comment.createdUtc}" }
                            )
                        }
                    }
                }
            }
        }
    }

    if (tv) {
        // A side column like the player panel; the sheet is for touch
        TvSideDialog(onDismiss) {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) {
                inputMode.requestInputMode(InputMode.Keyboard)
                withFrameNanos { } // not in the focus tree until laid out
                closeFocus.requestFocus()
            }
            content(
                Modifier.width(480.dp).fillMaxHeight().background(Color.Black).padding(top = 16.dp)
                    .closeOnBack(onDismiss)
                    .onPreviewKeyEvent { e ->
                        val right = e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight
                        if (right) onDismiss()
                        right
                    }
            )
        }
    } else ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Black,
        scrimColor = Scrim,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0x66FFFFFF)) }
    ) {
        content(Modifier.fillMaxWidth().fillMaxHeight(0.82f))
    }
}

/** How far to scroll inside a focused row that is taller than the list; 0 when focus may move on. */
internal fun tallRowScroll(offset: Int, size: Int, viewStart: Int, viewEnd: Int, down: Boolean): Int {
    val view = viewEnd - viewStart
    if (size <= view) return 0
    val hidden = if (down) offset + size - viewEnd else viewStart - offset
    if (hidden <= 2) return 0 // scroll rounding
    val step = minOf(hidden, view * 3 / 4)
    return if (down) step else -step
}

@Composable
private fun CommentRow(comment: RedditComment, modifier: Modifier = Modifier) {
    Surface(
        // Focusable so a remote can move down the list: the list scrolls to the focused row
        modifier = modifier.fillMaxWidth().focusRing().focusable(),
        shape = RoundedCornerShape(14.dp),
        color = SurfaceCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "u/${comment.author}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    val relTime = formatRelativeTime(comment.createdUtc)
                    if (relTime.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = relTime,
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SurfacePill
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.ArrowUpward,
                            contentDescription = "Upvotes",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = formatScore(comment.score),
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            if (comment.body.isNotEmpty()) Text(
                text = comment.body,
                color = TextPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            comment.images.forEachIndexed { i, image ->
                if (i > 0 || comment.body.isNotEmpty()) Spacer(Modifier.height(8.dp))
                val known = image.width > 0 && image.height > 0
                val ratio = if (known) (image.width.toFloat() / image.height).coerceIn(0.4f, 5f) else 1.5f
                // Never larger than the original (emotes are tiny) nor taller than 320 dp
                val maxWidth = minOf(if (known) image.width.toFloat() else 320f, 320f * ratio)
                ThumbnailImage(
                    url = image.url,
                    contentDescription = "Picture in comment",
                    modifier = Modifier.widthIn(max = maxWidth.dp).fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Fit,
                    fullSize = true,
                    alignment = Alignment.CenterStart // GIPHY sends no size, so the box can be wider than the GIF
                )
            }
        }
    }
}

@Composable
private fun CommentSkeletonList() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(4) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = SurfaceCard
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    ShimmerBox(modifier = Modifier.width(110.dp).height(14.dp))
                    Spacer(Modifier.height(10.dp))
                    ShimmerBox(modifier = Modifier.fillMaxWidth().height(14.dp))
                    Spacer(Modifier.height(6.dp))
                    ShimmerBox(modifier = Modifier.fillMaxWidth(0.7f).height(14.dp))
                }
            }
        }
    }
}

@Composable
private fun ShimmerBox(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1200, easing = LinearEasing)),
        label = "shimmerTranslate"
    )
    val brush = Brush.linearGradient(
        colors = listOf(SurfaceRaised, SurfaceBar, SurfaceRaised),
        start = Offset(translateAnim - 250f, translateAnim - 250f),
        end = Offset(translateAnim, translateAnim)
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(brush)
    )
}
