package com.lean.reddittube.ui.main

import com.lean.reddittube.theme.darkRingWhenFocused
import com.lean.reddittube.ui.main.components.focusRing
import com.lean.reddittube.ui.tv.isTvMode
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lean.reddittube.data.RedditPost
import com.lean.reddittube.theme.*

private val POPULAR_SUBREDDITS = listOf(
    "videos", "tiktokcringe", "unexpected", "youtubehaiku",
    "damnthatsinteresting", "nextfuckinglevel", "idiotsincars",
    "publicfreakout", "holdmybeer", "maybemaybemaybe",
    "gaming", "contagiouslaughter", "instant_regret", "oddlysatisfying"
)

private val POPULAR_VIDEO_TAGS = listOf(
    "Funny", "Gaming", "Satisfying", "Unexpected", "Pets & Animals",
    "Next Level", "Fails", "Music", "Science", "Memes", "Sports", "Nature"
)

private val SearchSurfaceBg = Color(0xFF141414)
private val SearchCardBg = Color(0xFF161616)
private val SearchCardHighlight = Color(0xFF1E1E1E)
private val SearchPillBg = Color(0xFF222222)
private val SearchBarBg = Color(0xFF181818)
private val SearchButtonBg = Color(0xFF1E1E1E)

enum class SearchTab(val label: String, val icon: ImageVector) {
    SUBREDDITS("Subreddits", Icons.Outlined.Subscriptions),
    VIDEOS("Videos", Icons.Outlined.PlayCircleOutline)
}

enum class SearchVideoFilter(val sortParam: String, val label: String) {
    RELEVANCE("relevance", "Relevance"),
    HOT("hot", "Hot"),
    TOP_DAY("top&t=day", "Top (Today)"),
    TOP_WEEK("top&t=week", "Top (This Week)"),
    TOP_ALL("top&t=all", "Top (All Time)"),
    NEW("new", "New"),
    COMMENTS("comments", "Most Discussed")
}

@Composable
fun SearchPage(
    /** False while the page is kept but hidden (TV), so its Back handler does not catch Back on another tab. */
    backEnabled: Boolean = true,
    /** Lets the TV layout send the focus to the search box when it enters the page from the rail. */
    fieldFocus: androidx.compose.ui.focus.FocusRequester? = null,
    currentSubreddit: String? = null,
    currentSubscribed: Set<String>,
    onSubscribeToggle: (String) -> Unit,
    onSubredditSelect: (String) -> Unit,
    searchResults: List<String>,
    onSearchQuery: (String, Boolean) -> Unit,
    onLoadMoreSubreddits: () -> Unit = {},
    isSubredditSearching: Boolean = false,
    isSubredditSearchingMore: Boolean = false,
    /** Whether the search has another page; without one the "Load More" button is hidden. */
    hasMoreSubreddits: Boolean = false,
    hasMoreVideos: Boolean = false,
    /** Set when the search failed, so that it is not shown as "nothing found". */
    subredditSearchError: String? = null,
    videoSearchError: String? = null,
    videoSearchResults: List<RedditPost>,
    isVideoSearching: Boolean,
    onLoadMoreVideos: () -> Unit = {},
    isVideoSearchingMore: Boolean = false,
    onVideoSearchQuery: (String, String, Boolean, String?) -> Unit,
    onVideoClick: (List<RedditPost>, Int) -> Unit,
    likedIds: Set<String> = emptySet(),
    onLike: (RedditPost) -> Unit = {},
    onCommentClick: (RedditPost) -> Unit = {},
    onScrollDirection: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val hapticFeedback = LocalHapticFeedback.current
    val sharedPreferences = remember { context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, Context.MODE_PRIVATE) }
    
    var activeSubredditFilter by rememberSaveable { mutableStateOf(currentSubreddit) }
    var selectedTab by rememberSaveable { mutableStateOf(if (currentSubreddit != null) SearchTab.VIDEOS else SearchTab.SUBREDDITS) }
    var selectedVideoFilter by rememberSaveable { mutableStateOf(SearchVideoFilter.RELEVANCE) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    // Only when the subreddit changes: returning to this page keeps the filter and tab the user picked
    var appliedSubreddit by rememberSaveable { mutableStateOf(currentSubreddit) }
    LaunchedEffect(currentSubreddit) {
        if (currentSubreddit != appliedSubreddit) {
            appliedSubreddit = currentSubreddit
            activeSubredditFilter = currentSubreddit
            if (currentSubreddit != null) selectedTab = SearchTab.VIDEOS
        }
    }

    var recentSearches by remember {
        mutableStateOf(
            readSearchHistory(sharedPreferences)
        )
    }

    // TV (fieldFocus set): the search box takes the focus whenever the focused item is about to disappear,
    // otherwise the remote is left with nothing selected
    val focusField: () -> Unit = {
        fieldFocus?.requestFocus()
        if (fieldFocus != null) keyboardController?.hide()
    }

    // Focus search skips the tab row from the box above it, so the box sends the focus there itself
    val tabFocus = remember { androidx.compose.ui.focus.FocusRequester() }

    BackHandler(enabled = backEnabled && searchQuery.isNotBlank()) {
        focusField()
        focusField()
        searchQuery = ""
        if (selectedTab == SearchTab.SUBREDDITS) {
            onSearchQuery("", true)
        } else {
            onVideoSearchQuery("", selectedVideoFilter.sortParam, true, activeSubredditFilter)
        }
    }

    LaunchedEffect(searchQuery, selectedTab, selectedVideoFilter, activeSubredditFilter) {
        if (searchQuery.isNotBlank()) {
            if (selectedTab == SearchTab.SUBREDDITS) {
                onSearchQuery(searchQuery, false)
            } else {
                onVideoSearchQuery(searchQuery, selectedVideoFilter.sortParam, false, activeSubredditFilter)
            }
        } else {
            // An empty box shows the suggestions on both tabs, however it was emptied
            onSearchQuery("", true)
            onVideoSearchQuery("", selectedVideoFilter.sortParam, true, activeSubredditFilter)
        }
    }

    val saveSearchHistory: (String) -> Unit = { query ->
        val clean = query.trim().lowercase().removePrefix("r/")
        if (clean.isNotBlank()) {
            val updated = (listOf(clean) + recentSearches.filterNot { it.equals(clean, ignoreCase = true) }).take(10)
            recentSearches = updated
            writeSearchHistory(sharedPreferences, updated)
        }
    }

    val removeSearchHistory: (String) -> Unit = { query ->
        val clean = query.trim().lowercase().removePrefix("r/")
        val updated = recentSearches.filterNot { it.equals(clean, ignoreCase = true) }
        recentSearches = updated
        writeSearchHistory(sharedPreferences, updated)
    }

    val handleSelectSubreddit: (String) -> Unit = { sub ->
        val clean = sub.trim().lowercase().removePrefix("r/")
        saveSearchHistory(clean)
        keyboardController?.hide()
        if (fieldFocus == null) focusManager.clearFocus()
        onSubredditSelect(clean)
    }

    val cleanQuery = searchQuery.trim().lowercase().removePrefix("/").removePrefix("r/")
    // Subreddit names have no spaces, the search text keeps them
    val typedSubreddit = typedSubredditName(searchQuery)
    val displaySubList = if (cleanQuery.isNotBlank()) {
        (listOf(typedSubreddit) + searchResults).filter { it.isNotBlank() }.distinctBy { it.lowercase() }
    } else {
        POPULAR_SUBREDDITS.filter { !currentSubscribed.contains(it.lowercase()) }
    }

    // The header (search bar, filter pill, tabs) collapses by exactly the distance the finger moves and
    // takes that scroll with it, so the list never shifts under the finger. The nav dock hides with it.
    var headerHeightPx by remember { mutableIntStateOf(0) }
    var headerOffsetPx by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(selectedTab, searchQuery) { headerOffsetPx = 0f }
    val headerHidden by remember { derivedStateOf { headerHeightPx > 0 && headerOffsetPx <= -headerHeightPx / 2f } }
    LaunchedEffect(headerHidden) { onScrollDirection(headerHidden) }
    val headerScope = rememberCoroutineScope()
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val headerScrollConnection = remember {
        object : NestedScrollConnection {
            // On release the header settles fully hidden or fully shown, never half way
            override suspend fun onPreFling(available: Velocity): Velocity {
                val hide = if (available.y != 0f) available.y < 0f else headerOffsetPx <= -headerHeightPx / 2f
                val target = if (hide) -headerHeightPx.toFloat() else 0f
                if (headerOffsetPx != target) settleJob = headerScope.launch {
                    animate(headerOffsetPx, target, animationSpec = tween(320)) { v, _ -> headerOffsetPx = v }
                }
                return Velocity.Zero
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Flings keep the header where the finger left it
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                settleJob?.cancel()
                val next = (headerOffsetPx + available.y).coerceIn(-headerHeightPx.toFloat(), 0f)
                val consumed = next - headerOffsetPx
                headerOffsetPx = next
                return Offset(0f, consumed)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .padding(top = if (isTvMode(LocalContext.current)) 20.dp else TopBarHeight + 2.dp)
            .nestedScroll(headerScrollConnection)
    ) {
      Box(
          Modifier
              .clipToBounds() // must come before layout, so it clips to the collapsed size
              .layout { measurable, constraints ->
                  val placeable = measurable.measure(constraints)
                  val offset = headerOffsetPx.roundToInt()
                  layout(placeable.width, (placeable.height + offset).coerceAtLeast(0)) { placeable.place(0, offset) }
              }
      ) {
      Column(
          Modifier.onSizeChanged {
              headerHeightPx = it.height
              headerOffsetPx = headerOffsetPx.coerceIn(-it.height.toFloat(), 0f)
          }
      ) {
        // Top Distinctive Search Bar
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .height(48.dp),
            shape = RoundedCornerShape(24.dp),
            color = SearchBarBg,
            shadowElevation = 4.dp
        ) {
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = when {
                            selectedTab == SearchTab.SUBREDDITS -> "Search subreddits (e.g. videos, gaming)..."
                            activeSubredditFilter != null -> "Search videos in r/$activeSubredditFilter..."
                            else -> "Search videos across Reddit..."
                        },
                        color = TextMuted,
                        fontSize = 12.5.sp
                    )
                },
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontSize = 13.sp,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                ),
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(SearchPillBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = "Search",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(SearchPillBg)
                                .clickable {
                                    focusField()
                                    searchQuery = ""
                                    if (selectedTab == SearchTab.SUBREDDITS) {
                                        onSearchQuery("", true)
                                    } else {
                                        onVideoSearchQuery("", selectedVideoFilter.sortParam, true, activeSubredditFilter)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Clear",
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Search,
                    keyboardType = KeyboardType.Text
                ),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboardController?.hide()
                        if (fieldFocus == null) focusManager.clearFocus()
                        if (cleanQuery.isNotBlank()) {
                            saveSearchHistory(cleanQuery)
                            if (selectedTab == SearchTab.SUBREDDITS) {
                                onSearchQuery(cleanQuery, true)
                            } else {
                                onVideoSearchQuery(cleanQuery, selectedVideoFilter.sortParam, true, activeSubredditFilter)
                            }
                        }
                    }
                ),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = Color.White,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().then(if (fieldFocus != null) Modifier.focusRequester(fieldFocus) else Modifier).onPreviewKeyEvent { e ->
                    // After the keyboard is dismissed with Back the field keeps focus and swallows Down, trapping a remote
                    // Left in an empty box leaves it for the TV rail
                    val direction = when {
                        e.type != KeyEventType.KeyDown -> null
                        e.key == Key.DirectionDown -> FocusDirection.Down
                        e.key == Key.DirectionLeft && fieldFocus != null && searchQuery.isEmpty() -> FocusDirection.Left
                        else -> null
                    }
                    if (direction == FocusDirection.Down && fieldFocus != null) tabFocus.requestFocus()
                    else if (direction != null) focusManager.moveFocus(direction)
                    direction != null
                }
            )
        }

        // Subreddit Scoped Search Filter Pill (when in custom subreddit)
        AnimatedVisibility(
            visible = activeSubredditFilter != null && selectedTab == SearchTab.VIDEOS,
            enter = fadeIn(tween(150)) + expandVertically(tween(150)),
            exit = fadeOut(tween(150)) + shrinkVertically(tween(150))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SearchCardBg,
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2E2E2E))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.FilterList,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "In r/$activeSubredditFilter",
                            color = TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(SearchPillBg)
                                .clickable {
                                    activeSubredditFilter = null
                                    if (searchQuery.isNotBlank()) {
                                        onVideoSearchQuery(searchQuery, selectedVideoFilter.sortParam, true, null)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Search all Reddit",
                                tint = TextSecondary,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Searching within subreddit",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        // Segmented Search Tab Bar [Subreddits | Videos]
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SearchSurfaceBg,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SearchTab.entries.forEach { tab ->
                    val isSelected = selectedTab == tab
                    Surface(
                        selected = isSelected,
                        onClick = { selectedTab = tab },
                        shape = RoundedCornerShape(11.dp),
                        color = if (isSelected) Color.White else Color.Transparent,
                        modifier = Modifier.weight(1f)
                            .then(if (isSelected) Modifier.focusRequester(tabFocus) else Modifier)
                            .focusRing(11.dp).darkRingWhenFocused(isSelected, 11.dp)
                            .semantics { role = Role.Tab }
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 7.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                tab.icon,
                                contentDescription = null,
                                tint = if (isSelected) Color.Black else TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                tab.label,
                                color = if (isSelected) Color.Black else TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
      }
      }

            // Tab Content
            when (selectedTab) {
                SearchTab.SUBREDDITS -> {
                    val subListState = rememberLazyListState()
                    val isNearSubEnd by remember {
                        derivedStateOf {
                            val total = subListState.layoutInfo.totalItemsCount
                            val lastVisible = subListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            total > 0 && lastVisible >= total - 3
                        }
                    }
                    LaunchedEffect(isNearSubEnd, cleanQuery, isSubredditSearchingMore) {
                        if (isNearSubEnd && cleanQuery.isNotBlank() && !isSubredditSearchingMore) {
                            onLoadMoreSubreddits()
                        }
                    }

                    LazyColumn(
                        state = subListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Recent Searches Chips
                        if (cleanQuery.isBlank() && recentSearches.isNotEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp, bottom = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Recent Searches", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Clear All",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.clickable {
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                            focusField()
                                            recentSearches = emptyList()
                                            writeSearchHistory(sharedPreferences, emptyList())
                                        }
                                    )
                                }
                            }

                            item {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(recentSearches, key = { it }) { recent ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = SearchCardBg,
                                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    modifier = Modifier.clickable {
                                                        focusField()
                                                        searchQuery = recent
                                                        onSearchQuery(recent, true)
                                                        saveSearchHistory(recent)
                                                    },
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Default.History, contentDescription = null, tint = TextMuted, modifier = Modifier.size(13.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(recent, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                Spacer(Modifier.width(6.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .size(18.dp)
                                                        .clip(CircleShape)
                                                        .background(SearchPillBg)
                                                        .clickable {
                                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            focusField()
                                                            removeSearchHistory(recent)
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Default.Close, contentDescription = "Remove search term", tint = TextMuted, modifier = Modifier.size(10.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (cleanQuery.isNotBlank()) "Matching Subreddits" else "Trending & Recommended Subreddits",
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (isSubredditSearching && cleanQuery.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Searching...",
                                            color = TextMuted,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                            }
                        }

                        items(displaySubList, key = { sub -> sub }) { sub ->
                            val isSubbed = currentSubscribed.contains(sub.lowercase())
                            val isExactTyped = cleanQuery.isNotBlank() && sub.equals(typedSubreddit, ignoreCase = true)

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp)),
                                shape = RoundedCornerShape(14.dp),
                                color = if (isExactTyped) SearchCardHighlight else SearchCardBg
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    // The row and the subscribe button are siblings: a button nested in a clickable
                                    // parent cannot be reached with the D-pad
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { handleSelectSubreddit(sub) }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(if (isExactTyped) Color.White else SearchPillBg),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = sub.take(1).uppercase(),
                                                color = if (isExactTyped) Color.Black else Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text("r/$sub", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (isExactTyped) {
                                                    Spacer(Modifier.width(6.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = SearchPillBg
                                                    ) {
                                                        Text(
                                                            text = "EXACT",
                                                            color = Color.White,
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = (if (isSubbed) "Subscribed • " else if (isExactTyped) "Exact match • " else "") +
                                                    if (fieldFocus != null) "Press OK to open feed" else "Tap to open feed",
                                                color = TextMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                            // A subscribed row leaves the popular list, so its focus moves on first (TV)
                                            if (fieldFocus != null && cleanQuery.isBlank()) focusManager.moveFocus(if (sub == displaySubList.last()) FocusDirection.Up else FocusDirection.Down)
                                            onSubscribeToggle(sub.lowercase())
                                        },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .focusRing(17.dp)
                                            .clip(CircleShape)
                                            .background(if (isSubbed) Color.White else SearchPillBg)
                                    ) {
                                        Icon(
                                            imageVector = if (isSubbed) Icons.Default.Check else Icons.Default.Add,
                                            contentDescription = if (isSubbed) "Subscribed" else "Subscribe",
                                            tint = if (isSubbed) Color.Black else Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (cleanQuery.isNotBlank() && !isSubredditSearching && searchResults.isEmpty() && cleanQuery.length >= 2) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SearchCardBg,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                ) {
                                    Text(
                                        text = subredditSearchError ?: "No other communities found for \"$cleanQuery\"." +
                                            if (typedSubreddit.isEmpty()) "" else " You can still ${if (fieldFocus != null) "select" else "tap"} r/$typedSubreddit above to browse it directly.",
                                        color = TextMuted,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        }

                        if (cleanQuery.isNotBlank() && ((hasMoreSubreddits && searchResults.isNotEmpty()) || isSubredditSearchingMore)) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (isSubredditSearchingMore) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                            modifier = Modifier.padding(8.dp)
                                        ) {
                                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Loading more subreddits...", color = TextSecondary, fontSize = 12.sp)
                                        }
                                    } else {
                                        Surface(
                                            onClick = { onLoadMoreSubreddits() },
                                            shape = RoundedCornerShape(14.dp),
                                            color = SearchButtonBg,
                                            modifier = Modifier.fillMaxWidth(0.7f).focusRing()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(vertical = 11.dp, horizontal = 14.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Default.ExpandMore, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Load More Subreddits", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SearchTab.VIDEOS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        // Filter Bar when search is active or has results
                        if (searchQuery.isNotBlank() || videoSearchResults.isNotEmpty()) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(SearchVideoFilter.entries.toTypedArray()) { filter ->
                                    val isSelected = selectedVideoFilter == filter
                                    Surface(
                                        onClick = {
                                            selectedVideoFilter = filter
                                            if (searchQuery.isNotBlank()) {
                                                onVideoSearchQuery(searchQuery, filter.sortParam, true, activeSubredditFilter)
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) Color.White else SearchCardBg,
                                        modifier = Modifier.focusRing(12.dp).darkRingWhenFocused(isSelected, 12.dp)
                                    ) {
                                        Text(
                                            text = filter.label,
                                            color = if (isSelected) Color.Black else TextSecondary,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if ((searchQuery.isBlank() || cleanQuery.length < 2) && videoSearchResults.isEmpty() && !isVideoSearching) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Recent Searches Chips
                                if (recentSearches.isNotEmpty()) {
                                    item {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 4.dp, bottom = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Recent Searches", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            Text(
                                                "Clear All",
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.clickable {
                                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    focusField()
                                                    recentSearches = emptyList()
                                                    writeSearchHistory(sharedPreferences, emptyList())
                                                }
                                            )
                                        }
                                    }

                                    item {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            items(recentSearches, key = { it }) { recent ->
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = SearchCardBg,
                                                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.clickable {
                                                                focusField()
                                                                searchQuery = recent
                                                                onVideoSearchQuery(recent, selectedVideoFilter.sortParam, true, activeSubredditFilter)
                                                                saveSearchHistory(recent)
                                                            },
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Icon(Icons.Default.History, contentDescription = null, tint = TextMuted, modifier = Modifier.size(13.dp))
                                                            Spacer(Modifier.width(6.dp))
                                                            Text(recent, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        }
                                                        Spacer(Modifier.width(6.dp))
                                                        Box(
                                                            modifier = Modifier
                                                                .size(18.dp)
                                                                .clip(CircleShape)
                                                                .background(SearchPillBg)
                                                                .clickable {
                                                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    focusField()
                                                                    removeSearchHistory(recent)
                                                                },
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Icon(Icons.Default.Close, contentDescription = "Remove search term", tint = TextMuted, modifier = Modifier.size(10.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                    }
                                }

                                item {
                                    Text(
                                        text = "Popular Video Topics",
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        POPULAR_VIDEO_TAGS.chunked(3).forEach { rowTags ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                rowTags.forEach { tag ->
                                                    Surface(
                                                        onClick = {
                                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            focusField()
                                                            searchQuery = tag
                                                            onVideoSearchQuery(tag, selectedVideoFilter.sortParam, true, activeSubredditFilter)
                                                            saveSearchHistory(tag)
                                                        },
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = SearchCardBg,
                                                        modifier = Modifier.weight(1f).focusRing(12.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.Center
                                                        ) {
                                                            Icon(Icons.Default.TrendingUp, contentDescription = null, tint = TextMuted, modifier = Modifier.size(13.dp))
                                                            Spacer(Modifier.width(4.dp))
                                                            Text(
                                                                text = tag,
                                                                color = TextPrimary,
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                item {
                                    Spacer(Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = SearchCardBg,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(20.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .background(SearchPillBg),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Outlined.PlayCircleOutline, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                            }
                                            Spacer(Modifier.height(10.dp))
                                            Text(
                                                text = if (cleanQuery.length == 1)
                                                    "Type at least 2 characters to search"
                                                else if (activeSubredditFilter != null)
                                                    "Search Videos in r/$activeSubredditFilter"
                                                else
                                                    "Search Across All Reddit Videos",
                                                color = TextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = if (cleanQuery.length == 1)
                                                    "Keep typing to search across video posts..."
                                                else if (activeSubredditFilter != null)
                                                    "Type any keyword above to find playable video clips in r/$activeSubredditFilter."
                                                else
                                                    "Type any keyword above to find playable video clips Reddit-wide.",
                                                color = TextMuted,
                                                fontSize = 12.sp,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (isVideoSearching) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(36.dp))
                                    Spacer(Modifier.height(14.dp))
                                    Text("Searching videos for \"$searchQuery\"...", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        } else if (videoSearchResults.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = SearchCardBg,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .background(SearchPillBg),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.SearchOff, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                                        }
                                        Spacer(Modifier.height(12.dp))
                                        Text(if (videoSearchError != null) "Search Failed" else "No Videos Found", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = videoSearchError ?: if (hasMoreVideos) "No playable videos in the first results for \"$searchQuery\". There are more to look through."
                                                else "No playable video posts matched \"$searchQuery\". Try different keywords or switch filters.",
                                            color = TextMuted,
                                            fontSize = 12.sp,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            lineHeight = 16.sp
                                        )
                                        Spacer(Modifier.height(16.dp))
                                        if (videoSearchError != null || hasMoreVideos) {
                                            Button(
                                                onClick = {
                                                    focusField()
                                                    if (videoSearchError != null) onVideoSearchQuery(searchQuery, selectedVideoFilter.sortParam, true, activeSubredditFilter)
                                                    else onLoadMoreVideos()
                                                },
                                                enabled = !isVideoSearchingMore,
                                                colors = ButtonDefaults.buttonColors(containerColor = SearchButtonBg, contentColor = Color.White),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.focusRing(10.dp)
                                            ) {
                                                Text(if (videoSearchError != null) "Try Again" else if (isVideoSearchingMore) "Searching..." else "Search Further", fontSize = 12.5.sp)
                                            }
                                            Spacer(Modifier.height(8.dp))
                                        }
                                        Button(
                                            onClick = {
                                                focusField()
                                                searchQuery = ""
                                                onVideoSearchQuery("", selectedVideoFilter.sortParam, true, activeSubredditFilter)
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = SearchButtonBg, contentColor = Color.White),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.focusRing(10.dp)
                                        ) {
                                            Text("Clear Search", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        } else {
                            val videoGridState = rememberLazyGridState()
                            val isNearVideoEnd by remember {
                                derivedStateOf {
                                    val total = videoGridState.layoutInfo.totalItemsCount
                                    val lastVisible = videoGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                    total > 0 && lastVisible >= total - 4
                                }
                            }
                            LaunchedEffect(isNearVideoEnd, searchQuery, isVideoSearchingMore, isVideoSearching) {
                                if (isNearVideoEnd && searchQuery.isNotBlank() && !isVideoSearchingMore && !isVideoSearching) {
                                    onLoadMoreVideos()
                                }
                            }

                            val tv = isTvMode(LocalContext.current)
                            val tvCols = com.lean.reddittube.ui.tv.tvColumns(LocalContext.current)
                            LazyVerticalGrid(
                                state = videoGridState,
                                columns = GridCells.Fixed(if (tv) tvCols else 1),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                                horizontalArrangement = Arrangement.spacedBy(if (tv) 16.dp else 0.dp),
                                verticalArrangement = Arrangement.spacedBy(if (tv) 16.dp else 10.dp)
                            ) {
                                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                    Text(
                                        text = "${videoSearchResults.size} Videos Found",
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    )
                                }

                                itemsIndexed(videoSearchResults, key = { index, post -> "${post.id}_$index" }) { index, post ->
                                    if (tv) com.lean.reddittube.ui.tv.TvVideoCard(post, onClick = { onVideoClick(videoSearchResults, index) }) else VideoCard(
                                        post = post,
                                        isLiked = likedIds.contains(post.id),
                                        onLike = onLike,
                                        onClick = { onVideoClick(videoSearchResults, index) },
                                        onSubredditClick = { sub -> onSubredditSelect(sub) },
                                        onCommentClick = onCommentClick
                                    )
                                }

                                if (cleanQuery.isNotBlank() && (hasMoreVideos || isVideoSearchingMore)) {
                                    item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 10.dp, bottom = 20.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            if (isVideoSearchingMore) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.Center,
                                                    modifier = Modifier.padding(8.dp)
                                                ) {
                                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(10.dp))
                                                    Text("Loading more videos...", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                                }
                                            } else {
                                                Surface(
                                                    onClick = { onLoadMoreVideos() },
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = SearchButtonBg,
                                                    modifier = Modifier.fillMaxWidth(0.8f).focusRing()
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp),
                                                        horizontalArrangement = Arrangement.Center,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.ExpandMore,
                                                            contentDescription = "Load More Videos",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            text = "Load More Videos (+20)",
                                                            color = Color.White,
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

private const val KEY_SEARCH_HISTORY = "search_history_list"

/** Newest first. Older versions kept a string set, which loses the order; it is read once. */
internal fun readSearchHistory(prefs: android.content.SharedPreferences): List<String> {
    val saved = prefs.getString(KEY_SEARCH_HISTORY, null)
        ?: return prefs.getStringSet("search_history", emptySet()).orEmpty().toList()
    val array = org.json.JSONArray(saved)
    return List(array.length()) { array.getString(it) }
}

internal fun writeSearchHistory(prefs: android.content.SharedPreferences, searches: List<String>) {
    prefs.edit().putString(KEY_SEARCH_HISTORY, org.json.JSONArray(searches).toString()).remove("search_history").apply()
}

/** The subreddit a typed text stands for ("/r/Aww" -> "aww"), or "" when it cannot be a subreddit name. */
internal fun typedSubredditName(text: String): String =
    text.lowercase().filterNot { it.isWhitespace() }.removePrefix("/").removePrefix("r/").removeSuffix("/")
        .takeIf { Regex("[a-z0-9_+]*[a-z0-9_]").matches(it) }.orEmpty()
