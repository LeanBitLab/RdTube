package com.lean.reddittube.ui.main

import com.lean.reddittube.ui.tv.tvOpenSubreddit
import com.lean.reddittube.ui.tv.isTvMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.lean.reddittube.theme.HPad
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.lean.reddittube.data.RedditPost
import com.lean.reddittube.ui.main.components.CommentsBottomSheet
import kotlinx.coroutines.launch

// full-screen player launched from the browse grid — plays the chosen video on the existing player
@Composable
fun PlayerScreen(
    viewModel: MainScreenViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val likedIds by viewModel.likedIdsFlow.collectAsStateWithLifecycle()
    val list by viewModel.playerList.collectAsStateWithLifecycle()
    val exploreState by viewModel.exploreState.collectAsStateWithLifecycle()
    val subscribedState by viewModel.subscribedState.collectAsStateWithLifecycle()
    val subscribedSubreddits by viewModel.subscribedSubreddits.collectAsStateWithLifecycle()
    val feed = viewModel.playerFeed

    val tv = isTvMode(LocalContext.current)
    // After Android ended the app in the background the player is restored without its videos
    LaunchedEffect(Unit) { if (list.isEmpty()) onBack() }
    var activeCommentPost by remember { mutableStateOf<RedditPost?>(null) }

    // The live feed (explore/subscribed) only adds posts at the end, so load-more grows the pager. A refresh or a
    // new subscription must not replace the opened list: that swaps the video being watched.
    val liveData: List<RedditPost> = when (feed) {
        "explore" -> (exploreState as? MainScreenUiState.Success)?.data ?: list
        "subscribed" -> (subscribedState as? MainScreenUiState.Success)?.data ?: list
        else -> list
    }
    var posts by remember(list) { mutableStateOf((list + liveData).distinctBy { it.id }) }
    LaunchedEffect(list, liveData) { posts = (posts + liveData).distinctBy { it.id } }
    val scope = rememberCoroutineScope()
    val liveLoadingMore = when (feed) {
        "explore" -> (exploreState as? MainScreenUiState.Success)?.isLoadingMore ?: false
        "subscribed" -> (subscribedState as? MainScreenUiState.Success)?.isLoadingMore ?: false
        else -> false
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (posts.isNotEmpty()) {
            VideoFeedContent(
                data = posts,
                modifier = Modifier.fillMaxSize(),
                startIndex = viewModel.playerStartIndex,
                isLoadingMore = liveLoadingMore,
                subscribedSet = subscribedSubreddits,
                onSubscribeToggle = viewModel::toggleSubscription,
                pinnedSubreddits = viewModel.pinnedSubreddits.collectAsStateWithLifecycle().value,
                onPinToggle = viewModel::togglePin,
                onRemoveVideo = { viewModel.markAsWatched(it) },
                onLike = viewModel::toggleLike,
                likedIds = likedIds,
                // The TV home opens the feed itself, so it can switch to Explore and focus it
                onSubredditClick = { sub -> if (tv) tvOpenSubreddit = sub else { viewModel.exploreRequested = true; viewModel.refreshExplore(sub) }; onBack() },
                onCommentClick = { activeCommentPost = it },
                onLoadMore = { if (feed != "other") viewModel.loadMore(feed != "subscribed") },
                onRefresh = {
                    val loadedBefore = viewModel.lastLoadId
                    val load = if (feed == "subscribed") viewModel.refreshSubscribed(viewModel.subscribedQuery, forceRefresh = true)
                        else viewModel.refreshExplore(forceRefresh = true)
                    // The one time the new feed replaces the opened list. The cached list is shown first and stays
                    // if the load fails, so only a newer load id counts.
                    if (feed != "other") scope.launch {
                        load.join()
                        val fresh = (if (feed == "subscribed") viewModel.subscribedState else viewModel.exploreState).value
                        if (fresh is MainScreenUiState.Success && fresh.loadId > loadedBefore) posts = fresh.data
                    }
                },
                isRefreshing = (if (feed == "subscribed") subscribedState else exploreState) is MainScreenUiState.Loading,
                onBack = onBack
            )
        }

        activeCommentPost?.let { post ->
            CommentsBottomSheet(
                post = post,
                viewModel = viewModel,
                onDismiss = { activeCommentPost = null }
            )
        }
    }
}
