package com.lean.reddittube.ui.main
import com.lean.reddittube.theme.*

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import com.lean.reddittube.ui.tv.isTvMode
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.lean.reddittube.ui.main.components.SectionLoadingIndicator
import androidx.media3.exoplayer.ExoPlayer
import com.lean.reddittube.data.RedditPost
import kotlinx.coroutines.launch

// Vertical pager for video feed with player recycling and pull-to-refresh
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoFeedContent(
    data: List<RedditPost>,
    modifier: Modifier = Modifier,
    subscribedSet: Set<String> = emptySet(),
    onSubscribeToggle: (String) -> Unit = {},
    pinnedSubreddits: List<String> = emptyList(),
    onPinToggle: (String) -> Unit = {},
    onRemoveVideo: (RedditPost) -> Unit = {},
    onLike: (RedditPost) -> Unit = {},
    likedIds: Set<String> = emptySet(),
    onSubredditClick: (String) -> Unit = {},
    onCommentClick: (RedditPost) -> Unit = {},
    onLoadMore: () -> Unit = {},
    onRefresh: () -> Unit = {},
    isLoadingMore: Boolean = false,
    isRefreshing: Boolean = false,
    startIndex: Int = 0,
    onBack: (() -> Unit)? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val sharedPreferences = remember { context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, android.content.Context.MODE_PRIVATE) }
    val defaultUnmuted = remember { sharedPreferences.getBoolean("pref_default_unmuted", true) }

    val distinctData = remember(data) { data.distinctBy { it.id } }
    val pagerState = rememberPagerState(
        initialPage = startIndex.coerceIn(0, (distinctData.size - 1).coerceAtLeast(0)),
        pageCount = { distinctData.size }
    )
    val coroutineScope = rememberCoroutineScope()
    var edgeGestureActive by remember { mutableStateOf(false) }
    val activity = context as? Activity
    val autoMuteNsfw = remember { sharedPreferences.getBoolean("pref_auto_mute_nsfw", true) }
    var isMuted by remember { mutableStateOf(!defaultUnmuted) }
    var isRotationLocked by remember {
        mutableStateOf(sharedPreferences.getBoolean("pref_rotation_locked", true))
    }

    DisposableEffect(activity) {
        val initialBrightness = activity?.window?.attributes?.screenBrightness
            ?: android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        val savedBright = sharedPreferences.getFloat("pref_brightness", -1f)
        if (savedBright > 0f && activity != null) {
            val lp = activity.window.attributes
            lp.screenBrightness = savedBright
            activity.window.attributes = lp
        }
        onDispose {
            // Hand rotation back to the system: forcing portrait here froze every other page for good
            if (!isTvMode(context)) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.attributes?.let { lp ->
                lp.screenBrightness = initialBrightness
                activity.window.attributes = lp
            }
        }
    }

    // Automatically unmute when user increases volume with physical hardware buttons
    val currentIsMuted by rememberUpdatedState(isMuted)
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                    val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                    if (streamType == AudioManager.STREAM_MUSIC) {
                        val newVol = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
                        val prevVol = intent.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1)
                        if (newVol > prevVol && newVol > 0 && currentIsMuted) {
                            isMuted = false
                        } else if (newVol == 0 && !currentIsMuted) {
                            isMuted = true
                        }
                    }
                }
            }
        }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {}
        }
    }

    // Keyed on the post, not the list: load-more must not mute a video the user unmuted
    val currentPost = distinctData.getOrNull(pagerState.currentPage)
    LaunchedEffect(currentPost?.id) {
        if (currentPost != null && autoMuteNsfw && currentPost.over18) {
            isMuted = true
        }
    }

    val onNext: () -> Unit = {
        coroutineScope.launch {
            val next = pagerState.currentPage + 1
            if (next < distinctData.size) {
                pagerState.animateScrollToPage(next)
            } else {
                onLoadMore()
            }
        }
    }

    val prefetchThreshold = remember { prefetchDistance(context) }

    // trigger loadMore when user approaches end of feed
    val currentPage by remember { derivedStateOf { pagerState.currentPage } }
    LaunchedEffect(currentPage, distinctData.size, isLoadingMore) {
        if (currentPage >= (distinctData.size - prefetchThreshold).coerceAtLeast(0) && !isLoadingMore && distinctData.isNotEmpty()) {
            onLoadMore()
        }
    }

    // player recycling — release players for pages far from current
    val visibleRange = (currentPage - 2).coerceAtLeast(0)..(currentPage + 2).coerceAtMost(distinctData.size - 1)

    val pullToRefreshState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullToRefreshState,
        modifier = modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullToRefreshState,
                isRefreshing = isRefreshing,
                containerColor = SurfaceBase,
                color = BrandRed,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = !edgeGestureActive,
                key = { index -> if (index in distinctData.indices) distinctData[index].id else index }
            ) { pageIndex ->
                Box(modifier = Modifier.fillMaxSize()) {
                    // Only keep composable alive if within visible range, else placeholder
                    if (pageIndex in visibleRange && pageIndex in distinctData.indices) {
                        if (distinctData[pageIndex].isImage) ImagePage(
                            post = distinctData[pageIndex],
                            isActive = pagerState.currentPage == pageIndex,
                            onPreviousVideo = { coroutineScope.launch { pagerState.animateScrollToPage((pageIndex - 1).coerceAtLeast(0)) } },
                            onNextVideo = { coroutineScope.launch { pagerState.animateScrollToPage((pageIndex + 1).coerceAtMost(distinctData.lastIndex)) } },
                            isLiked = distinctData[pageIndex].id in likedIds,
                            onLike = onLike,
                            onHide = { post -> onRemoveVideo(post); onNext() },
                            isSubscribed = distinctData[pageIndex].subreddit.lowercase() in subscribedSet,
                            onSubscribeToggle = onSubscribeToggle,
                            isPinned = pinnedSubreddits.any { it.equals(distinctData[pageIndex].subreddit, ignoreCase = true) },
                            onPinToggle = onPinToggle,
                            onCommentClick = onCommentClick,
                            onSubredditClick = onSubredditClick,
                            onBack = onBack
                        ) else VideoPage(
                            post = distinctData[pageIndex],
                            isActive = pagerState.currentPage == pageIndex,
                            isMuted = isMuted,
                            onMuteChange = { isMuted = it },
                            isRotationLocked = isRotationLocked,
                            onRotationLockChange = { locked ->
                                isRotationLocked = locked
                                sharedPreferences.edit().putBoolean("pref_rotation_locked", locked).apply()
                            },
                            subscribedSet = subscribedSet,
                            onSubscribeToggle = onSubscribeToggle,
                            isPinned = pinnedSubreddits.any { it.equals(distinctData[pageIndex].subreddit, ignoreCase = true) },
                            onPinToggle = onPinToggle,
                            onRemoveVideo = onRemoveVideo,
                            onLike = onLike,
                            isLiked = distinctData[pageIndex].id in likedIds,
                            onSwipeAdvance = onNext,
                            onNext = onNext,
                            onPreviousVideo = { coroutineScope.launch { pagerState.animateScrollToPage((pageIndex - 1).coerceAtLeast(0)) } },
                            onNextVideo = { coroutineScope.launch { pagerState.animateScrollToPage((pageIndex + 1).coerceAtMost(distinctData.lastIndex)) } },
                            onSubredditClick = onSubredditClick,
                            onCommentClick = onCommentClick,
                            onBack = onBack,
                            onRefresh = onRefresh,
                            onEdgeGesture = { edgeGestureActive = it }
                        )
                    } else if (pageIndex in distinctData.indices) {
                        // Placeholder to maintain pager structure without heavy player
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = distinctData[pageIndex].title,
                                color = Color.White.copy(alpha = 0.3f),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Sleek glassmorphic minimal loading badge overlay when fetching next video batch
            AnimatedVisibility(
                visible = isLoadingMore && currentPage >= (distinctData.size - 5).coerceAtLeast(0),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 72.dp),
                enter = fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.9f),
                exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.9f)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SurfacePill,
                    shadowElevation = 8.dp
                ) {
                    SectionLoadingIndicator(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        label = "Loading more videos…"
                    )
                }
            }
        }
    }
}

/** How many posts before the end the next page is requested, from the "prefetch depth" setting. */
internal fun prefetchDistance(context: android.content.Context): Int {
    val depth = context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, android.content.Context.MODE_PRIVATE)
        .getString("pref_prefetch_depth", null).orEmpty()
    return when {
        depth.contains("5") -> 3
        depth.contains("20") -> 10
        else -> 5
    }
}
