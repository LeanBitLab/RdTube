package com.lean.reddittube.ui.main

import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lean.reddittube.data.RedditError
import com.lean.reddittube.data.RedditPost
import com.lean.reddittube.theme.*
import com.lean.reddittube.ui.main.components.CommentsBottomSheet
import com.lean.reddittube.ui.main.components.SearchBottomSheet
import com.lean.reddittube.ui.main.components.SectionLoadingIndicator
import com.lean.reddittube.ui.main.components.SupportDialog
import com.lean.reddittube.ui.main.components.focusRing
import com.lean.reddittube.ui.main.components.shouldShowSupportDialog
import com.lean.reddittube.ui.main.components.SortBottomSheet
import com.lean.reddittube.ui.main.components.ThumbnailImage
import com.lean.reddittube.utils.formatDuration
import com.lean.reddittube.utils.formatRelativeTime
import com.lean.reddittube.utils.formatScore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class NavTabItem(
    val title: String,
    val unselectedIcon: ImageVector,
    val selectedIcon: ImageVector
) {
    EXPLORE("Explore", Icons.Outlined.Explore, Icons.Filled.Explore),
    SUBSCRIBED("Subs", Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions),
    SEARCH("Search", Icons.Outlined.Search, Icons.Filled.Search),
    LIBRARY("Library", Icons.Outlined.VideoLibrary, Icons.Filled.VideoLibrary),
    ABOUT("About", Icons.Outlined.Info, Icons.Filled.Info)
}

@OptIn(ExperimentalMaterial3Api::class)
internal fun android.content.Context.findActivity(): android.app.Activity? {
    var ctx = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is android.app.Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
fun HomeScreen(
    viewModel: MainScreenViewModel,
    onItemClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val exploreState by viewModel.exploreState.collectAsStateWithLifecycle()
    val subscribedState by viewModel.subscribedState.collectAsStateWithLifecycle()
    val subscribedSubreddits by viewModel.subscribedSubreddits.collectAsStateWithLifecycle()

    val coroutineScope = rememberCoroutineScope()
    val horizontalPagerState = rememberPagerState(pageCount = { 5 })

    var bottomBarVisible by remember { mutableStateOf(true) }
    var activeCommentPost by remember { mutableStateOf<RedditPost?>(null) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showSupportDialog by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (shouldShowSupportDialog(context)) showSupportDialog = true }
    if (showSupportDialog) SupportDialog(onClose = { showSupportDialog = false })
    else com.lean.reddittube.ui.main.components.AutoUpdateCheck()
    var lastBackPressTime by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        if (exploreState is MainScreenUiState.Loading) viewModel.refreshExplore()
        if (subscribedSubreddits.isNotEmpty() && subscribedState is MainScreenUiState.Loading) {
            viewModel.refreshSubscribed(subscribedSubreddits.sorted().joinToString("+"))
        }
    }
    LaunchedEffect(horizontalPagerState.currentPage) {
        bottomBarVisible = true
    }

    // Refreshes what is on screen, which may be a single subreddit opened from the feed
    fun refreshSubscribedFeed() = viewModel.refreshSubscribed(
        viewModel.subscribedQuery.ifEmpty { subscribedSubreddits.sorted().joinToString("+") }, forceRefresh = true
    )

    fun refreshCurrentFeed() {
        if (horizontalPagerState.currentPage == 0) {
            viewModel.refreshExplore(forceRefresh = true)
        } else if (horizontalPagerState.currentPage == 1) {
            refreshSubscribedFeed()
        }
    }

    val defaultExploreQuery = MainScreenViewModel.DEFAULT_EXPLORE_FEED
    val defaultSubscribedQuery = remember(subscribedSubreddits) { subscribedSubreddits.sorted().joinToString("+") }
    val isCustomExplore = viewModel.exploreQuery != defaultExploreQuery
    val isCustomSubscribed = viewModel.subscribedQuery.isNotEmpty() && viewModel.subscribedQuery != defaultSubscribedQuery

    // Saveable: this screen is disposed while the player is open
    val tabBackStack = rememberSaveable(saver = listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<Int>, Int>(save = { it.toList() }, restore = { it.toMutableStateList() })) { mutableStateListOf<Int>() }
    var originPageBeforeExplore by rememberSaveable { mutableStateOf<Int?>(null) }
    var handledExploreQuery by rememberSaveable { mutableStateOf(defaultExploreQuery) }

    LaunchedEffect(viewModel.exploreQuery) {
        // Coming back from the player is no reason to leave the tab, unless a subreddit was picked there
        val isNewRequest = viewModel.exploreRequested || viewModel.exploreQuery != handledExploreQuery
        viewModel.exploreRequested = false
        handledExploreQuery = viewModel.exploreQuery
        if (isNewRequest && viewModel.exploreQuery != defaultExploreQuery && horizontalPagerState.currentPage != 0) {
            if (originPageBeforeExplore == null) {
                originPageBeforeExplore = horizontalPagerState.currentPage
            }
            tabBackStack.clear()
            horizontalPagerState.scrollToPage(0)
        }
    }

    BackHandler(enabled = true) {
        when {
            horizontalPagerState.currentPage == 0 && isCustomExplore -> {
                viewModel.refreshExplore(defaultExploreQuery)
                if (originPageBeforeExplore != null) {
                    val targetPage = originPageBeforeExplore!!
                    originPageBeforeExplore = null
                    coroutineScope.launch { horizontalPagerState.animateScrollToPage(targetPage) }
                }
            }
            horizontalPagerState.currentPage == 1 && isCustomSubscribed -> {
                viewModel.refreshSubscribed(defaultSubscribedQuery)
            }
            tabBackStack.isNotEmpty() -> {
                tabBackStack.removeAt(tabBackStack.lastIndex)
                val target = tabBackStack.lastOrNull() ?: 0
                coroutineScope.launch { horizontalPagerState.animateScrollToPage(target) }
            }
            horizontalPagerState.currentPage != 0 -> {
                coroutineScope.launch { horizontalPagerState.animateScrollToPage(0) }
            }
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressTime < 2000L) {
                    context.findActivity()?.finish()
                } else {
                    lastBackPressTime = now
                    Toast.makeText(context, "Swipe back again to exit", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val likedIds by viewModel.likedIdsFlow.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = horizontalPagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = false,
            beyondViewportPageCount = 1
        ) { pageIndex ->
            when (pageIndex) {
                0 -> BrowseGrid(
                    feedKey = "${viewModel.exploreQuery}_${viewModel.currentSort}",
                    uiState = exploreState,
                    likedIds = likedIds,
                    onLike = viewModel::toggleLike,
                    onItemClick = { list: List<RedditPost>, index: Int ->
                        viewModel.openPlayer(list, index, "explore")
                        onItemClick()
                    },
                    onSubredditClick = { sub ->
                        viewModel.refreshExplore(sub)
                        coroutineScope.launch { horizontalPagerState.scrollToPage(0) }
                    },
                    onCommentClick = { post -> activeCommentPost = post },
                    onLoadMore = { viewModel.loadMore(true) },
                    onRefresh = { viewModel.refreshExplore(forceRefresh = true) },
                    onRemoveVideo = viewModel::hidePost,
                    onScrollDirection = { bottomBarVisible = !it },
                    isLoadingMore = (exploreState as? MainScreenUiState.Success)?.isLoadingMore ?: false
                )
                1 -> BrowseGrid(
                    feedKey = "${viewModel.subscribedQuery}_${viewModel.currentSort}",
                    uiState = subscribedState,
                    likedIds = likedIds,
                    onLike = viewModel::toggleLike,
                    onItemClick = { list: List<RedditPost>, index: Int -> viewModel.openPlayer(list, index, "subscribed"); onItemClick() },
                    onSubredditClick = { sub ->
                        viewModel.refreshSubscribed(sub)
                    },
                    onCommentClick = { post -> activeCommentPost = post },
                    onLoadMore = { viewModel.loadMore(false) },
                    onRefresh = { refreshSubscribedFeed() },
                    onRemoveVideo = viewModel::hidePost,
                    onScrollDirection = { bottomBarVisible = !it },
                    isLoadingMore = (subscribedState as? MainScreenUiState.Success)?.isLoadingMore ?: false
                )
                2 -> SearchPage(
                    // The pager also composes this page while a neighbour is on screen
                    backEnabled = horizontalPagerState.currentPage == 2,
                    currentSubreddit = if (isCustomExplore) viewModel.exploreQuery else null,
                    currentSubscribed = subscribedSubreddits,
                    onSubscribeToggle = viewModel::toggleSubscription,
                    onSubredditSelect = { sub ->
                        originPageBeforeExplore = 2
                        tabBackStack.clear()
                        viewModel.refreshExplore(sub)
                        coroutineScope.launch { horizontalPagerState.animateScrollToPage(0) }
                    },
                    searchResults = viewModel.searchResults.collectAsStateWithLifecycle().value,
                    onSearchQuery = { query, immediate -> viewModel.searchSubreddits(query, immediate) },
                    onLoadMoreSubreddits = { viewModel.loadMoreSubreddits() },
                    isSubredditSearching = viewModel.isSubredditSearching.collectAsStateWithLifecycle().value,
                    isSubredditSearchingMore = viewModel.isSubredditSearchingMore.collectAsStateWithLifecycle().value,
                    hasMoreSubreddits = viewModel.subredditSearchCursor.collectAsStateWithLifecycle().value != null,
                    hasMoreVideos = viewModel.videoSearchCursor.collectAsStateWithLifecycle().value != null,
                    subredditSearchError = viewModel.subredditSearchError.collectAsStateWithLifecycle().value,
                    videoSearchError = viewModel.videoSearchError.collectAsStateWithLifecycle().value,
                    videoSearchResults = viewModel.videoSearchResults.collectAsStateWithLifecycle().value,
                    isVideoSearching = viewModel.isVideoSearching.collectAsStateWithLifecycle().value,
                    onLoadMoreVideos = { viewModel.loadMoreVideos() },
                    isVideoSearchingMore = viewModel.isVideoSearchingMore.collectAsStateWithLifecycle().value,
                    onVideoSearchQuery = { query, sort, immediate, sub ->
                        viewModel.searchVideos(query, sort = sort, immediate = immediate, subreddit = sub)
                    },
                    onVideoClick = { list, index ->
                        viewModel.openPlayer(list, index, "search")
                        onItemClick()
                    },
                    likedIds = likedIds,
                    onLike = viewModel::toggleLike,
                    onCommentClick = { post -> activeCommentPost = post },
                    onScrollDirection = { bottomBarVisible = !it },
                    modifier = Modifier.fillMaxSize()
                )
                3 -> LibraryPage(
                    viewModel = viewModel,
                    onItemClick = { list, index ->
                        viewModel.openPlayer(list, index, "other")
                        onItemClick()
                    },
                    onSubredditClick = { sub ->
                        originPageBeforeExplore = 3
                        tabBackStack.clear()
                        viewModel.refreshExplore(sub)
                        coroutineScope.launch { horizontalPagerState.scrollToPage(0) }
                    },
                    onCommentClick = { post -> activeCommentPost = post }
                )
                4 -> AboutPage(
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Minimal Clean Top Header: Subreddit header with search / Brand mark on left, Sort button on right
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(TopBarHeight)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = HPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (isCustomExplore && horizontalPagerState.currentPage == 0) {
                    // Custom Subreddit Title on Top Left with Back Arrow
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(SurfacePill)
                                .clickable {
                                    viewModel.refreshExplore(defaultExploreQuery)
                                    if (originPageBeforeExplore != null) {
                                        val target = originPageBeforeExplore!!
                                        originPageBeforeExplore = null
                                        coroutineScope.launch { horizontalPagerState.animateScrollToPage(target) }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = "r/${viewModel.exploreQuery}",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    // Brand Logo
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (horizontalPagerState.currentPage != 0) {
                                    coroutineScope.launch { horizontalPagerState.animateScrollToPage(0) }
                                } else {
                                    viewModel.refreshExplore(defaultExploreQuery)
                                }
                            }
                        )
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(Color.White, shape = RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Rd", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("Tube", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                    }
                }

                // Top Right Controls (Sort trigger)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Sort Trigger Pill on Top Right (visible when on Explore or Subscribed feed)
                    AnimatedVisibility(
                        visible = horizontalPagerState.currentPage == 0 || horizontalPagerState.currentPage == 1,
                        enter = fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.9f),
                        exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.9f)
                    ) {
                        Surface(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .clickable { showSortSheet = true },
                            shape = RoundedCornerShape(17.dp),
                            color = SurfacePill
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Sort,
                                    contentDescription = "Sort",
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = viewModel.currentSort.label,
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Controls & Floating Pill Dock Container
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Ultra-Smooth, Minimalist Monochrome Floating Pill Navigation Dock
            AnimatedVisibility(
                visible = bottomBarVisible || horizontalPagerState.currentPage == 3 || horizontalPagerState.currentPage == 4,
                enter = slideInVertically(tween(320), initialOffsetY = { it * 2 }) + fadeIn(tween(280)),
                exit = slideOutVertically(tween(320), targetOffsetY = { it * 2 }) + fadeOut(tween(250))
            ) {
                FloatingPillNavBar(
                    selectedTab = NavTabItem.entries[horizontalPagerState.currentPage],
                    onTabSelected = { tab ->
                        if (tab.ordinal == 1 && subscribedSubreddits.isEmpty()) {
                            Toast.makeText(context, "No subreddits subscribed yet! Use search.", Toast.LENGTH_SHORT).show()
                        } else if (tab.ordinal != horizontalPagerState.currentPage) {
                            if (tab.ordinal == 0) {
                                tabBackStack.clear()
                            } else {
                                tabBackStack.remove(tab.ordinal)
                                tabBackStack.add(tab.ordinal)
                            }
                            coroutineScope.launch {
                                horizontalPagerState.animateScrollToPage(
                                    page = tab.ordinal,
                                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                                )
                            }
                        }
                    }
                )
            }
        }

        // Bottom Sort Sheet
        if (showSortSheet) {
            SortBottomSheet(
                currentSort = viewModel.currentSort,
                onSortSelected = { viewModel.setSort(it) },
                onDismiss = { showSortSheet = false }
            )
        }

        // Comments Bottom Sheet
        activeCommentPost?.let { post ->
            CommentsBottomSheet(
                post = post,
                viewModel = viewModel,
                onDismiss = { activeCommentPost = null }
            )
        }
    }
}

@Composable
private fun FloatingPillNavBar(
    selectedTab: NavTabItem,
    onTabSelected: (NavTabItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val items = NavTabItem.entries
    val haptic = LocalHapticFeedback.current

    val springSpec = spring<androidx.compose.ui.unit.Dp>(
        stiffness = 850f,
        dampingRatio = 0.85f
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RoundedCornerShape(28.dp),
        color = SurfaceBar,
        shadowElevation = 10.dp,
        tonalElevation = 0.dp
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val tabWidth = maxWidth / items.size

            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selectedTab.ordinal,
                animationSpec = springSpec,
                label = "PillIndicator"
            )

            // Animated sliding high-contrast white highlight pill
            Box(
                modifier = Modifier
                    .padding(vertical = 5.dp, horizontal = 5.dp)
                    .width(tabWidth - 10.dp)
                    .fillMaxHeight()
                    .offset(x = indicatorOffset)
                    .clip(RoundedCornerShape(23.dp))
                    .background(Color.White)
            )

            Row(modifier = Modifier.fillMaxSize()) {
                items.forEach { tab ->
                    val isSelected = tab == selectedTab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .selectable(
                                selected = isSelected,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onTabSelected(tab)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = null,
                                tint = if (isSelected) Color.Black else TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.title,
                                color = if (isSelected) Color.Black else TextMuted,
                                fontSize = 10.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

// grid browse for a feed, with infinite scroll trigger
@Composable
private fun BrowseGrid(
    /** The feed shown: its scroll position belongs to it alone. */
    feedKey: String,
    uiState: MainScreenUiState,
    likedIds: Set<String>,
    onLike: (RedditPost) -> Unit,
    onItemClick: (List<RedditPost>, Int) -> Unit,
    onSubredditClick: (String) -> Unit = {},
    onCommentClick: (RedditPost) -> Unit = {},
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onRemoveVideo: (RedditPost) -> Unit = {},
    isLoadingMore: Boolean,
    onScrollDirection: (Boolean) -> Unit = {}
) {
    val hapticFeedback = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    var showRefreshingBadge by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.size >= 2) {
                            var totalY = 0f
                            var active = true
                            while (active) {
                                val dragEvent = awaitPointerEvent()
                                if (dragEvent.changes.size < 2) {
                                    active = false
                                    break
                                }
                                val firstChange = dragEvent.changes.firstOrNull() ?: break
                                if (firstChange.pressed) {
                                    val deltaY = firstChange.position.y - firstChange.previousPosition.y
                                    totalY += deltaY
                                    if (totalY > 150f) {
                                        dragEvent.changes.forEach { it.consume() }
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onRefresh()
                                        showRefreshingBadge = true
                                        coroutineScope.launch {
                                            delay(1400)
                                            showRefreshingBadge = false
                                        }
                                        // One refresh per gesture: wait until all fingers are up
                                        while (awaitPointerEvent().changes.any { it.pressed }) Unit
                                        active = false
                                        break
                                    }
                                } else {
                                    active = false
                                    break
                                }
                            }
                        }
                    }
                }
            }
    ) {
        when (uiState) {
            MainScreenUiState.Loading -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(top = TopBarHeight + 8.dp, start = 12.dp, end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    repeat(4) {
                        val transition = rememberInfiniteTransition(label = "shimmer")
                        val pulseAlpha by transition.animateFloat(
                            initialValue = 0.12f,
                            targetValue = 0.30f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(800, easing = LinearEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "pulseAlpha"
                        )
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = SurfaceCard.copy(alpha = pulseAlpha)
                        ) {}
                    }
                }
            }
            is MainScreenUiState.Error -> {
                ErrorPage(
                    error = uiState.throwable,
                    subscribedSet = emptySet(),
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize()
                )
            }
            is MainScreenUiState.Success -> {
                val data = uiState.data
                if (data.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(top = TopBarHeight),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Default.VideoLibrary,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "No videos available",
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Try searching subreddits or refresh",
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = onRefresh,
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Refresh", color = Color.Black, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    val distinctData = remember(data) { data.distinctBy { it.id } }
                    // Another feed starts at the top
                    val gridState = key(feedKey) { rememberLazyGridState() }
                    val context = LocalContext.current
                    val prefetchThreshold = remember { prefetchDistance(context) }
                    LaunchedEffect(gridState, gridState.firstVisibleItemIndex, distinctData.size, isLoadingMore) {
                        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: gridState.firstVisibleItemIndex
                        if (distinctData.isNotEmpty() && !isLoadingMore && lastVisible >= (distinctData.size - prefetchThreshold).coerceAtLeast(0)) {
                            onLoadMore()
                        }
                    }
                    var prevIndex by remember { mutableIntStateOf(0) }
                    var prevOffset by remember { mutableIntStateOf(0) }
                    LaunchedEffect(gridState) {
                        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
                            .collect { (index, offset) ->
                                val atTop = index == 0 && offset == 0
                                val scrollingDown = index > prevIndex || (index == prevIndex && offset > prevOffset)
                                prevIndex = index
                                prevOffset = offset
                                onScrollDirection(!atTop && scrollingDown)
                            }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) 3 else 1),
                        state = gridState,
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(top = TopBarHeight, bottom = 8.dp),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(
                            items = distinctData,
                            key = { _, post -> post.id }
                        ) { index, post ->
                            VideoCard(
                                post = post,
                                isLiked = likedIds.contains(post.id),
                                onLike = onLike,
                                onClick = { onItemClick(distinctData, index) },
                                onSubredditClick = onSubredditClick,
                                onCommentClick = onCommentClick,
                                onRemoveVideo = onRemoveVideo
                            )
                        }
                        if (isLoadingMore) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "loading_more_indicator") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
                                    contentAlignment = Alignment.Center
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
                }
            }
        }

        // Transient top-center "Refreshing feed…" badge
        AnimatedVisibility(
            visible = showRefreshingBadge,
            enter = fadeIn(tween(150)) + slideInVertically(tween(150)) { h -> -h },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { h -> -h },
            modifier = Modifier
                .statusBarsPadding()
                .padding(top = TopBarHeight + 8.dp)
                .align(Alignment.TopCenter)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfacePill,
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "Refreshing feed…",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun VideoCard(
    post: RedditPost,
    isLiked: Boolean,
    onLike: (RedditPost) -> Unit,
    onClick: () -> Unit,
    onSubredditClick: (String) -> Unit = {},
    onCommentClick: (RedditPost) -> Unit = {},
    /** Long press hides the card; null for lists that cannot remove it. */
    onRemoveVideo: ((RedditPost) -> Unit)? = null
) {
    val coroutineScope = rememberCoroutineScope()
    var isHiding by remember { mutableStateOf(false) }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val cardScale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = spring(
            stiffness = 300f,
            dampingRatio = Spring.DampingRatioNoBouncy
        ),
        label = "VideoCardScale"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = cardScale
                scaleY = cardScale
            }
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .focusRing(16.dp)
                // Not a bare gesture detector: screen readers and keyboards must be able to play and hide too
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClickLabel = if (post.isImage) "View picture" else "Play",
                    onLongClickLabel = if (onRemoveVideo == null) null else if (post.isImage) "Hide picture" else "Hide video",
                    onLongClick = if (onRemoveVideo == null) null else {
                        {
                            if (!isHiding) {
                                isHiding = true
                                coroutineScope.launch {
                                    delay(300)
                                    onRemoveVideo(post)
                                }
                            }
                        }
                    },
                    onClick = { if (!isHiding) onClick() }
                ),
            shape = RoundedCornerShape(16.dp),
            color = SurfaceCard,
            shadowElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                        .background(Color.Black)
                ) {
                    ThumbnailImage(url = post.thumbnailUrl, contentDescription = post.title, modifier = Modifier.fillMaxSize(), isImage = post.isImage)

                    // Bottom-Left Overlay: Minimal Relative Date Badge
                    val dateStr = formatRelativeTime(post.createdUtc)
                    if (dateStr.isNotEmpty()) {
                        Surface(
                            modifier = Modifier
                                .padding(10.dp)
                                .align(Alignment.BottomStart),
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.85f)
                        ) {
                            Text(
                                text = dateStr,
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    // Bottom-Right Overlays: 18+ Micro Badge & Media Indicator (IMG/GIF/VID + Duration)
                    val isGif = post.isGifMedia
                    val typeLabel = if (isGif) "GIF" else if (post.isImage) "IMG" else "VID"
                    val durationStr = formatDuration(post.duration)

                    Row(
                        modifier = Modifier
                            .padding(10.dp)
                            .align(Alignment.BottomEnd),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (post.over18) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFF222222)
                            ) {
                                Text(
                                    text = "18+",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.85f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = typeLabel,
                                    color = if (isGif) Color(0xFF90CAF9) else Color(0xFFBDBDBD),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                if (durationStr.isNotEmpty()) {
                                    Text(
                                        text = durationStr,
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    // Center Play Overlay Icon (a picture has nothing to play)
                    if (!post.isImage) Box(
                        modifier = Modifier
                            .size(42.dp)
                            .align(Alignment.Center)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.70f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = "Play video",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Metadata Details
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        post.title,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 19.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Upvote / Like Button
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .toggleable(value = isLiked, role = Role.Switch) { onLike(post) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    if (isLiked) Icons.Default.ThumbUp else Icons.Default.ThumbUpOffAlt,
                                    contentDescription = "Like",
                                    tint = if (isLiked) Color.White else TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    formatScore(if (isLiked) post.score + 1 else post.score),
                                    color = if (isLiked) Color.White else TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            // Comments Counter & Opener
                            if (post.numComments > 0) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onCommentClick(post) }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        Icons.Default.ChatBubbleOutline,
                                        contentDescription = "Comments",
                                        tint = TextMuted,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        formatScore(post.numComments),
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        // Subreddit tag
                        if (post.subreddit.isNotEmpty()) {
                            Text(
                                text = "r/${post.subreddit}",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { onSubredditClick(post.subreddit) },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Hiding overlay indicator
        AnimatedVisibility(
            visible = isHiding,
            enter = fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.92f),
            exit = fadeOut(tween(150)),
            modifier = Modifier.matchParentSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SurfacePill,
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = "Hidden",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Card Hidden",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorPage(
    error: RedditError,
    subscribedSet: Set<String>,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val message = error.message ?: "Unknown error"
    val isNoSubscriptions = message.contains("No subscribed subreddits") || message.contains("No subscriptions")

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(if (isNoSubscriptions) 32.dp else 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (isNoSubscriptions) {
            Icon(Icons.Default.Add, contentDescription = "Add", tint = Color.White, modifier = Modifier.size(64.dp))
            Spacer(modifier = Modifier.height(16.dp))
            Text("No Subscriptions", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Tap the search bar in the bottom controls to discover and subscribe to subreddits.",
                color = Color.LightGray,
                fontSize = 14.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                lineHeight = 20.sp
            )
        } else {
            Text("Failed to load videos.", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            Text(message, color = Color.LightGray, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onRefresh, colors = ButtonDefaults.buttonColors(containerColor = Color.White)) {
                Text("Try Again", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}
