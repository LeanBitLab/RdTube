package com.lean.reddittube.ui.tv

import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import androidx.compose.runtime.rememberCoroutineScope
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lean.reddittube.data.RedditPost
import com.lean.reddittube.theme.SurfaceBar
import com.lean.reddittube.theme.SurfaceRaised
import com.lean.reddittube.theme.TextMuted
import com.lean.reddittube.theme.TextPrimary
import com.lean.reddittube.theme.TextSecondary
import com.lean.reddittube.ui.main.LibraryPage
import com.lean.reddittube.ui.main.MainScreenUiState
import com.lean.reddittube.ui.main.MainScreenViewModel
import com.lean.reddittube.ui.main.SearchPage
import com.lean.reddittube.ui.main.findActivity
import com.lean.reddittube.ui.main.components.CommentsBottomSheet
import com.lean.reddittube.ui.main.components.SupportDialog
import com.lean.reddittube.ui.main.components.shouldShowSupportDialog
import com.lean.reddittube.ui.main.components.MinimalButton
import com.lean.reddittube.ui.main.components.SortBottomSheet
import com.lean.reddittube.ui.main.components.ThumbnailImage
import com.lean.reddittube.utils.formatDuration
import com.lean.reddittube.utils.formatScore

private val RAIL_COLLAPSED = 80.dp
/** How long rail focus must rest on a tab before its page opens. */
private const val RAIL_SETTLE_MS = 150L
/** Time a rebuilt grid gets to focus the clicked card. */
private const val FOCUS_RESTORE_MS = 500L
// Settings is not kept: its pairing dialog must close when the tab is left
private val KEPT_TABS = listOf(TvTab.EXPLORE, TvTab.SUBSCRIBED, TvTab.SEARCH, TvTab.LIBRARY).map { it.ordinal }
private val RAIL_EXPANDED = 200.dp

private enum class TvTab(val label: String, val icon: ImageVector) {
    EXPLORE("Explore", Icons.Filled.Explore),
    SUBSCRIBED("Subs", Icons.Filled.Subscriptions),
    SEARCH("Search", Icons.Filled.Search),
    LIBRARY("Library", Icons.Filled.VideoLibrary),
    SETTINGS("Settings", Icons.Filled.Settings)
}

/**
 * Android TV home: a left navigation rail and a content area, all reachable with the D-pad.
 * Reuses the phone's view model, search, library and about pages; only the feeds get a TV grid.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun TvHomeScreen(
    viewModel: MainScreenViewModel,
    onItemClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val exploreState by viewModel.exploreState.collectAsStateWithLifecycle()
    val subscribedState by viewModel.subscribedState.collectAsStateWithLifecycle()
    val subscribed by viewModel.subscribedSubreddits.collectAsStateWithLifecycle()
    val pinned by viewModel.pinnedSubreddits.collectAsStateWithLifecycle()
    val likedIds by viewModel.likedIdsFlow.collectAsStateWithLifecycle()

    var page by rememberSaveable { mutableIntStateOf(0) }
    // The rail highlight follows focus at once; the page (heavy to compose) follows once focus rests, so
    // stepping past Search or Library on the way to another tab never builds them
    var railPage by remember { mutableIntStateOf(page) }
    LaunchedEffect(page) { railPage = page }
    LaunchedEffect(railPage) {
        if (railPage != page) { delay(RAIL_SETTLE_MS); page = railPage }
    }
    var showSupportDialog by rememberSaveable { mutableStateOf(false) }
    val appContext = LocalContext.current
    LaunchedEffect(Unit) { if (shouldShowSupportDialog(appContext)) showSupportDialog = true }
    if (showSupportDialog) SupportDialog(onClose = { showSupportDialog = false })
    else com.lean.reddittube.ui.main.components.AutoUpdateCheck(showDialog = false)
    // Nothing has focus when the screen opens, so the first D-pad press would do nothing
    val railFocus = remember { List(TvTab.entries.size) { FocusRequester() } }
    val pinFocus = remember(pinned) { pinned.associateWith { FocusRequester() } }
    var pinMenu by remember { mutableStateOf<String?>(null) } // the pin whose menu is open
    var railFocused by remember { mutableStateOf(false) }
    var contentFocused by remember { mutableStateOf(false) }
    val updateAvailable by com.lean.reddittube.utils.AppUpdater.available.collectAsStateWithLifecycle()
    val inputMode = LocalInputModeManager.current
    // Clickable items can only take focus in keyboard input mode; a TV starts in it, a phone
    // with a keyboard (the forced TV layout) has to be switched.
    LaunchedEffect(Unit) {
        inputMode.requestInputMode(InputMode.Keyboard)
        if (tvOpenSubreddit != null) return@LaunchedEffect // handled below
        // Back from the player the clicked card takes the focus; the rail does if that card is gone
        if (tvFocusPostId != null) delay(FOCUS_RESTORE_MS)
        if (tvFocusPostId != null || !contentFocused) {
            tvFocusPostId = null
            railFocus[page].requestFocus()
        }
    }
    // A subreddit opened from Search or Library: focus its first video once loaded
    val scope = rememberCoroutineScope()
    var firstVideoJob by remember { mutableStateOf<Job?>(null) }
    // The tab a subreddit was opened from: Back returns there, like on the phone
    var originPage by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastBackPress by remember { mutableLongStateOf(0L) }
    fun openSubreddit(sub: String, railItem: FocusRequester) {
        if (page != TvTab.EXPLORE.ordinal) originPage = page
        // Until the new feed arrives the state still holds the previous one
        // (loading more copies the state but keeps its list, so compare the lists)
        val previous = (viewModel.exploreState.value as? MainScreenUiState.Success)?.data?.takeIf { sub != viewModel.exploreQuery }
        viewModel.refreshExplore(sub)
        page = TvTab.EXPLORE.ordinal
        railPage = page
        railItem.requestFocus()
        firstVideoJob?.cancel()
        firstVideoJob = scope.launch {
            val feed = viewModel.exploreState.first { it is MainScreenUiState.Success && it.data !== previous } as MainScreenUiState.Success
            // Not if the user has moved on while it loaded
            if (railFocused && page == TvTab.EXPLORE.ordinal) tvFocusPostId = feed.data.firstOrNull()?.id
        }
    }
    val openSubreddit: (String) -> Unit = { openSubreddit(it, railFocus[TvTab.EXPLORE.ordinal]) }
    var showSort by remember { mutableStateOf(false) }
    var commentPost by remember { mutableStateOf<RedditPost?>(null) }

    LaunchedEffect(Unit) {
        if (exploreState is MainScreenUiState.Loading) viewModel.refreshExplore()
        // With no subscriptions this shows the "No subscribed subreddits" message instead of loading forever
        if (subscribedState is MainScreenUiState.Loading) {
            viewModel.refreshSubscribed(subscribed.sorted().joinToString("+"))
        }
    }

    val customExplore = viewModel.exploreQuery != MainScreenViewModel.DEFAULT_EXPLORE_FEED
    val pinOfFeed = pinned.find { it.equals(viewModel.exploreQuery, ignoreCase = true) }
    LaunchedEffect(Unit) {
        tvOpenSubreddit?.let {
            tvOpenSubreddit = null
            tvFocusPostId = null
            openSubreddit(it)
        }
    }

    // Back leaves a subreddit feed or any other tab first; only then does a second press exit the app.
    // The focused item goes away with the page, so the focus is moved along.
    BackHandler {
        val origin = originPage
        when {
            page != 0 -> { page = 0; railFocus[0].requestFocus() }
            customExplore && origin != null -> {
                originPage = null
                firstVideoJob?.cancel()
                viewModel.refreshExplore(MainScreenViewModel.DEFAULT_EXPLORE_FEED)
                page = origin
                railFocus[origin].requestFocus()
            }
            customExplore -> openSubreddit(MainScreenViewModel.DEFAULT_EXPLORE_FEED)
            System.currentTimeMillis() - lastBackPress < 2000L -> appContext.findActivity()?.finish()
            else -> {
                lastBackPress = System.currentTimeMillis()
                Toast.makeText(appContext, "Press Back again to exit", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val openPlayer: (List<RedditPost>, Int, String) -> Unit = { list, index, feed ->
        viewModel.openPlayer(list, index, feed)
        onItemClick()
    }

    // The rail floats over the content, so opening it never reflows the grid
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Box(modifier = Modifier.fillMaxSize().padding(start = RAIL_COLLAPSED).onFocusChanged { contentFocused = it.hasFocus }) {
            // A page stays composed once opened and is only hidden: coming back to it costs no rebuild and keeps
            // its scroll position and typed text. Hidden, it takes no focus and draws nothing.
            val keptGrids = remember { mutableStateListOf<Int>() }
            LaunchedEffect(page) { if (page in KEPT_TABS && page !in keptGrids) keptGrids.add(page) }
            @Composable
            fun KeptGrid(tab: TvTab, content: @Composable (shown: Boolean) -> Unit) {
                if (tab.ordinal != page && tab.ordinal !in keptGrids) return
                val shown = tab.ordinal == page
                Box(Modifier.fillMaxSize().then(if (shown) Modifier else Modifier.graphicsLayer { alpha = 0f }.focusProperties { canFocus = false; enter = { FocusRequester.Cancel } }.focusGroup())) { content(shown) }
            }
            KeptGrid(TvTab.EXPLORE) { shown ->
                TvFeedGrid(
                    title = if (customExplore) "r/${viewModel.exploreQuery}" else "",
                    pinned = pinOfFeed != null,
                    onPin = { viewModel.togglePin(viewModel.exploreQuery) },
                    state = exploreState,
                    onClick = { list, i -> openPlayer(list, i, "explore") },
                    onHide = viewModel::hidePost,
                    onLoadMore = { viewModel.loadMore(true) },
                    onRefresh = { viewModel.refreshExplore(forceRefresh = true) },
                    onSort = { showSort = true },
                    shown = shown
                )
            }
            KeptGrid(TvTab.SUBSCRIBED) { shown ->
                TvFeedGrid(
                    title = "",
                    state = subscribedState,
                    onClick = { list, i -> openPlayer(list, i, "subscribed") },
                    onHide = viewModel::hidePost,
                    onLoadMore = { viewModel.loadMore(false) },
                    onRefresh = { viewModel.refreshSubscribed(subscribed.sorted().joinToString("+"), forceRefresh = true) },
                    onSort = { showSort = true },
                    shown = shown
                )
            }
            val searchField = remember { FocusRequester() }
            KeptGrid(TvTab.SEARCH) { shown ->
                // Right from the rail lands on the search box, not on whichever row is level with the rail tab
                Box(Modifier.fillMaxSize().focusProperties { enter = { if (tvFocusPostId != null) FocusRequester.Default else searchField } }.focusGroup()) {
                SearchPage(
                    currentSubreddit = if (customExplore) viewModel.exploreQuery else null,
                    currentSubscribed = subscribed,
                    onSubscribeToggle = viewModel::toggleSubscription,
                    onSubredditSelect = openSubreddit,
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
                    onVideoClick = { list, i -> openPlayer(list, i, "search") },
                    likedIds = likedIds,
                    onLike = viewModel::toggleLike,
                    onCommentClick = { commentPost = it },
                    backEnabled = shown,
                    fieldFocus = searchField,
                    modifier = Modifier.fillMaxSize()
                )
                }
            }
            KeptGrid(TvTab.LIBRARY) { shown ->
                LibraryPage(
                    viewModel = viewModel,
                    onItemClick = { list, i -> openPlayer(list, i, "other") },
                    onSubredditClick = openSubreddit,
                    onCommentClick = { commentPost = it },
                    columns = remember(shown) { tvColumns(appContext) }
                )
            }
            if (page == TvTab.SETTINGS.ordinal) TvSettingsScreen(Modifier.fillMaxSize())
        }

        // The pin whose feed is open is highlighted instead of Explore
        val openPin = pinOfFeed.takeIf { railPage == TvTab.EXPLORE.ordinal }
        val railWidth by animateDpAsState(if (railFocused) RAIL_EXPANDED else RAIL_COLLAPSED, label = "TvRailWidth")
        Column(
            modifier = Modifier
                .fillMaxHeight().width(railWidth).background(SurfaceBar)
                .onFocusChanged { railFocused = it.hasFocus }
                // Coming back from the content lands on the open tab, not the nearest one
                .focusProperties { enter = { openPin?.let { pinFocus[it] } ?: railFocus[page] } }
                .focusGroup()
                // Many pins do not fit on the screen
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp, horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
        ) {
            TvTab.entries.forEach { tab ->
                if (tab == TvTab.SETTINGS) pinned.forEach { sub ->
                    key(sub) {
                        TvRailItem(
                            "r/$sub", selected = sub == openPin, expanded = railFocused,
                            // Only OK opens a pin: loading every feed the focus passes would use up Reddit's request limit
                            onFocus = {}, onSelect = { openSubreddit(sub, pinFocus.getValue(sub)) },
                            onLongSelect = { pinMenu = sub },
                            modifier = Modifier.focusRequester(pinFocus.getValue(sub))
                        ) { tint ->
                            Box(Modifier.size(28.dp).background(tint, CircleShape), Alignment.Center) {
                                Text(sub.take(1).uppercase(), color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                TvRailItem(
                    tab.label, selected = railPage == tab.ordinal && (tab != TvTab.EXPLORE || openPin == null), expanded = railFocused,
                    onFocus = { railPage = tab.ordinal },
                    onSelect = {
                        railPage = tab.ordinal
                        page = tab.ordinal
                        // With a pin open, OK on Explore is the way back to the Explore feed
                        if (tab == TvTab.EXPLORE && openPin != null) {
                            openSubreddit(MainScreenViewModel.DEFAULT_EXPLORE_FEED)
                            originPage = null
                        }
                    },
                    modifier = Modifier.focusRequester(railFocus[tab.ordinal])
                ) { tint ->
                    Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
                    if (tab == TvTab.SETTINGS && updateAvailable != null) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(Color(0xFFE53935), CircleShape))
                }
            }
        }
    }

    pinMenu?.let { sub ->
        val i = pinned.indexOf(sub)
        val place = "${i + 1} of ${pinned.size}"
        TvSideDialog({ pinMenu = null }) {
            TvPlayerPanel(
                // Both move rows stay at the ends of the list, so the focused row never disappears
                items = listOfNotNull(
                    if (pinned.size > 1) TvPanelItem(Icons.Filled.KeyboardArrowUp, "Move up", place) { viewModel.movePin(sub, -1) } else null,
                    if (pinned.size > 1) TvPanelItem(Icons.Filled.KeyboardArrowDown, "Move down", place) { viewModel.movePin(sub, 1) } else null,
                    TvPanelItem(Icons.Filled.PushPin, "Unpin r/$sub", closeAfter = true) {
                        // The pin takes the focus with it: move it to a neighbour, else to the open tab
                        ((pinned.getOrNull(i + 1) ?: pinned.getOrNull(i - 1))?.let { pinFocus[it] } ?: railFocus[page]).requestFocus()
                        viewModel.togglePin(sub)
                    }
                ),
                onClose = { pinMenu = null }
            )
        }
    }
    if (showSort) {
        SortBottomSheet(
            currentSort = viewModel.currentSort,
            onSortSelected = { viewModel.setSort(it) },
            onDismiss = { showSort = false }
        )
    }
    commentPost?.let { CommentsBottomSheet(post = it, viewModel = viewModel, onDismiss = { commentPost = null }) }
}

@Composable
private fun TvRailItem(
    label: String,
    selected: Boolean,
    expanded: Boolean,
    onFocus: () -> Unit,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    /** Long-press OK: opens the menu of a pin. */
    onLongSelect: (() -> Unit)? = null,
    icon: @Composable BoxScope.(tint: Color) -> Unit
) {
    val tint = if (selected) Color.White else TextSecondary
    Row(
        modifier = modifier
            .fillMaxWidth()
            // Moving the focus onto a rail item opens its page, like a TV launcher
            .onFocusChanged { if (it.isFocused) onFocus() }
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent)
            .combinedClickable(onLongClickLabel = if (onLongSelect == null) null else "Move or unpin", onLongClick = onLongSelect, onClick = onSelect)
            .semantics { contentDescription = label }
            .padding(vertical = 12.dp, horizontal = 12.dp),
        // Icon-only rail: centre the icon so the highlight has equal margins on both sides
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box { icon(tint) }
        if (expanded) {
            Spacer(Modifier.width(14.dp))
            Text(label, color = tint, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TvFeedGrid(
    title: String,
    state: MainScreenUiState,
    pinned: Boolean = false,
    onPin: () -> Unit = {},
    onClick: (List<RedditPost>, Int) -> Unit,
    onHide: (RedditPost) -> Unit,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onSort: () -> Unit,
    shown: Boolean
) {
    val context = LocalContext.current
    // Read each time the grid is shown, so a column change made in Settings applies on return
    val columns = remember(shown) { tvColumns(context) }
    // The grid fills the page behind Sort and Refresh, so focus search finds nothing "below" them
    val gridFocus = remember { FocusRequester() }
    val refreshFocus = remember { FocusRequester() }
    // The message's button leaves with the message: move focus to the header Refresh first
    val refreshKeepingFocus = { refreshFocus.requestFocus(); onRefresh() }
    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        when (state) {
            is MainScreenUiState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = Color.White) }
            is MainScreenUiState.Error -> TvFeedMessage(state.throwable.message ?: "Something went wrong", "Retry", refreshKeepingFocus)
            // gridFocus stays attached: Down from Sort and Refresh asks for it
            is MainScreenUiState.Success -> if (state.data.isEmpty()) {
                TvFeedMessage("No videos available", "Refresh", refreshKeepingFocus, Modifier.focusRequester(gridFocus).focusGroup())
            } else {
                // New list for another subreddit starts at the top, although the grid stays composed
                val gridState = key(title) { rememberLazyGridState() }
                val nearEnd by remember(gridState) {
                    derivedStateOf {
                        val total = gridState.layoutInfo.totalItemsCount
                        val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        total > 0 && last >= total - 6
                    }
                }
                // A page of only known posts leaves the list as it was, so ask again when it finishes. A failed
                // page looks the same: 3 tries, renewed when the list changes or the end is scrolled to again.
                val loadTries = remember(gridState, state.data.size, nearEnd) { intArrayOf(0) }
                LaunchedEffect(gridState, nearEnd, state.data.size, state.isLoadingMore) {
                    if (nearEnd && !state.isLoadingMore && loadTries[0]++ < 3) onLoadMore()
                }
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(columns),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    // Top padding leaves room for the floating buttons; cards scroll under them
                    contentPadding = PaddingValues(top = 76.dp, bottom = 20.dp),
                    modifier = Modifier.fillMaxSize().focusRequester(gridFocus).focusGroup()
                ) {
                    items(state.data, key = { it.id }) { post ->
                        TvVideoCard(post, onClick = { onClick(state.data, state.data.indexOf(post)) }, onHide = {
                            // The hidden card held the focus: hand it to its neighbour
                            val i = state.data.indexOf(post)
                            tvFocusPostId = (state.data.getOrNull(i + 1) ?: state.data.getOrNull(i - 1))?.id
                            if (tvFocusPostId == null) refreshFocus.requestFocus()
                            onHide(post)
                        })
                    }
                }
            }
        }
        val pill = Modifier.background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
        val toGrid = Modifier.onPreviewKeyEvent { e ->
            val down = e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown && state is MainScreenUiState.Success
            if (down) gridFocus.requestFocus()
            down
        }
        Row(Modifier.fillMaxWidth().padding(top = 20.dp).then(toGrid), verticalAlignment = Alignment.CenterVertically) {
            // The rail already names the tab: a heading shows only for a custom subreddit
            if (title.isNotEmpty()) Text(title, color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = pill.padding(horizontal = 12.dp, vertical = 4.dp))
            Spacer(Modifier.weight(1f))
            if (title.isNotEmpty()) {
                MinimalButton(modifier = pill, onClick = onPin, label = if (pinned) "Unpin" else "Pin") { Icon(Icons.Filled.PushPin, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.width(12.dp))
            }
            MinimalButton(modifier = pill, onClick = onSort, label = "Sort") { Icon(Icons.Filled.Sort, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(12.dp))
            MinimalButton(modifier = pill.focusRequester(refreshFocus), onClick = onRefresh, label = "Refresh") { Icon(Icons.Filled.Refresh, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
        }
    }
}

@Composable
private fun TvFeedMessage(message: String, action: String, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(message, color = TextSecondary, fontSize = 16.sp)
        Spacer(Modifier.size(16.dp))
        MinimalButton(onClick = onRefresh, label = action) { Icon(Icons.Filled.Refresh, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
    }
}

/** Grid columns chosen in TV settings; the Library and Search lists use the same count as the home grid. */
internal fun tvColumns(context: Context): Int =
    context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, Context.MODE_PRIVATE).getInt(PREF_TV_COLUMNS, DEFAULT_TV_COLUMNS)

/** The card that takes the focus as soon as it is shown: the one that opened the player, or the first of a new feed. */
internal var tvFocusPostId by mutableStateOf<String?>(null)

/** A subreddit picked in the player, opened when the home screen comes back. */
internal var tvOpenSubreddit: String? = null

/** The TV grid card. [onHide] (long-press OK) is optional: a list that cannot hide posts leaves it null. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvVideoCard(post: RedditPost, onClick: () -> Unit, onHide: (() -> Unit)? = null) {
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    if (tvFocusPostId == post.id) LaunchedEffect(Unit) {
        withFrameNanos { } // not in the focus tree until laid out
        focus.requestFocus()
    }
    Column(
        modifier = Modifier
            .focusRequester(focus)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused && tvFocusPostId == post.id) tvFocusPostId = null
            }
            // Long-pressing OK hides the video, like a long press on a card on the phone
            .combinedClickable(onClick = { tvFocusPostId = post.id; onClick() }, onLongClick = onHide)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceRaised)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            ThumbnailImage(url = post.thumbnailUrl, contentDescription = post.title, modifier = Modifier.fillMaxSize(), isImage = post.isImage)
            Row(Modifier.align(Alignment.BottomEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val badge = Modifier.background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp)
                if (post.over18) Text("18+", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = badge)
                if (post.isGifMedia || post.isImage) Text(if (post.isGifMedia) "GIF" else "IMG", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = badge)
                if (post.duration > 0) Text(formatDuration(post.duration), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = badge)
            }
        }
        Column(Modifier.padding(10.dp)) {
            // One line on every card keeps the grid even; the focused card scrolls the full title
            Text(
                post.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (focused) Modifier.basicMarquee(initialDelayMillis = 600) else Modifier
            )
            Text("r/${post.subreddit}  ·  ${formatScore(post.score)}", color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
