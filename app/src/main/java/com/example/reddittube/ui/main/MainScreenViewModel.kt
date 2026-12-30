package com.lean.reddittube.ui.main

import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lean.reddittube.data.DataRepository
import com.lean.reddittube.data.RedditComment
import com.lean.reddittube.data.RedditError
import com.lean.reddittube.data.RedditPost
import com.lean.reddittube.utils.toJson
import com.lean.reddittube.utils.toRedditPost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

// Simplified UI state container. Now manages separate states for Explore and Subscribed sections.
@Immutable
sealed interface MainScreenUiState {
    data object Loading : MainScreenUiState
    data class Error(val throwable: RedditError) : MainScreenUiState
    /** [loadId] grows with every fresh load from the network; 0 for a cached list. Load-more and hiding keep it. */
    data class Success(val data: List<RedditPost>, val isLoadingMore: Boolean = false, val loadId: Long = 0) : MainScreenUiState
}

// sort options for Reddit feed
enum class SortOption(val value: String, val label: String, val description: String) {
    HOT("hot", "Hot", "Trending videos right now"),
    NEW("new", "New", "Latest uploaded video clips"),
    RISING("rising", "Rising", "Rapidly gaining popularity"),
    TOP_DAY("top?t=day", "Top (Today)", "Highest voted in the past 24 hours"),
    TOP_WEEK("top?t=week", "Top (This Week)", "Top rated videos this week"),
    TOP_MONTH("top?t=month", "Top (This Month)", "Top rated videos this month"),
    TOP_YEAR("top?t=year", "Top (This Year)", "Best videos of the entire year"),
    TOP_ALL("top?t=all", "Top (All Time)", "Greatest all-time highest voted videos")
}

class MainScreenViewModel(
    private val dataRepository: DataRepository,
    // Off-Main work (JSON for prefs/feed caches); tests pass their test dispatcher
    private val backgroundDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {
    private val _exploreState = MutableStateFlow<MainScreenUiState>(MainScreenUiState.Loading)
    val exploreState: StateFlow<MainScreenUiState> = _exploreState.asStateFlow()

    private val _subscribedState = MutableStateFlow<MainScreenUiState>(MainScreenUiState.Loading)
    val subscribedState: StateFlow<MainScreenUiState> = _subscribedState.asStateFlow()

    companion object {
        const val DEFAULT_EXPLORE_FEED = "videos+tiktokcringe+unexpected+youtubehaiku+damnthatsinteresting+nextfuckinglevel+idiotsincars+publicfreakout+holdmybeer+maybemaybemaybe+gaming+contagiouslaughter+oddlysatisfying"
        private const val WATCHED_CAP = 1000
        private const val LIKED_CAP = 1000
        private const val FEED_CACHE_KEYS = "feed_cache_keys"
        private const val FEED_CACHE_KEEP = 12
        private const val SEARCH_CACHE_MAX = 30

        // Search result caches are only touched on Main; bounded so a long session can't grow them forever
        private fun <K, V> lruMap(max: Int): MutableMap<K, V> = object : LinkedHashMap<K, V>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?) = size > max
        }
        private const val CACHE_STALE_DURATION_MS = 5 * 60 * 1000L // 5 minutes
        private const val LOAD_MORE_COOLDOWN_MS = 10_000L
    }

    var exploreQuery = DEFAULT_EXPLORE_FEED
        private set
    var subscribedQuery = ""
        private set
    /** Set when a subreddit is picked in the player, so that Home shows Explore when it returns. */
    var exploreRequested = false

    var currentSort: SortOption by mutableStateOf(SortOption.HOT)
        private set

    private val _searchResults = MutableStateFlow<List<String>>(emptyList())
    val searchResults: StateFlow<List<String>> = _searchResults.asStateFlow()

    private val _videoSearchResults = MutableStateFlow<List<RedditPost>>(emptyList())
    val videoSearchResults: StateFlow<List<RedditPost>> = _videoSearchResults.asStateFlow()

    private val _isVideoSearching = MutableStateFlow(false)
    val isVideoSearching: StateFlow<Boolean> = _isVideoSearching.asStateFlow()

    private val _isSubredditSearchingMore = MutableStateFlow(false)
    val isSubredditSearchingMore: StateFlow<Boolean> = _isSubredditSearchingMore.asStateFlow()

    private val _isVideoSearchingMore = MutableStateFlow(false)
    val isVideoSearchingMore: StateFlow<Boolean> = _isVideoSearchingMore.asStateFlow()

    private val _subredditSearchResults = MutableStateFlow<List<RedditPost>>(emptyList())
    val subredditSearchResults: StateFlow<List<RedditPost>> = _subredditSearchResults.asStateFlow()

    private val _isSubredditSearching = MutableStateFlow(false)
    val isSubredditSearching: StateFlow<Boolean> = _isSubredditSearching.asStateFlow()

    private val _isSubredditSearchActive = MutableStateFlow(false)
    val isSubredditSearchActive: StateFlow<Boolean> = _isSubredditSearchActive.asStateFlow()

    private var inSubredditSearchJob: Job? = null
    private var inSubredditSearchAfter: String? = null
    private var currentInSubredditSearchQuery: String = ""
    private var currentInSubredditSearchTarget: String = ""
    private val inSubredditSearchCache = lruMap<String, PagedVideoCache>(SEARCH_CACHE_MAX)

    // list + index opened from the browse/home grid, played by PlayerScreen
    private val _playerList = MutableStateFlow<List<RedditPost>>(emptyList())
    val playerList: StateFlow<List<RedditPost>> = _playerList.asStateFlow()
    var playerStartIndex = 0
        private set

    var playerFeed = "explore"
        private set

    fun openPlayer(list: List<RedditPost>, index: Int, feed: String = "explore") {
        _playerList.value = list
        playerStartIndex = index
        playerFeed = feed
    }

    private val lastExploreRefreshTime = ConcurrentHashMap<String, Long>()
    private val lastSubscribedRefreshTime = ConcurrentHashMap<String, Long>()
    private val prefs = dataRepository.getContext().getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, android.content.Context.MODE_PRIVATE)
    private val _subscribedSubreddits = MutableStateFlow(
        prefs.getStringSet("subscriptions", setOf("funny", "videos"))!!
            .map { it.lowercase() }.toSet()
    )
    val subscribedSubreddits: StateFlow<Set<String>> = _subscribedSubreddits.asStateFlow()

    fun toggleSubscription(sub: String) {
        val next = sub.lowercase().trim().replace(" ", "")
        if (next.isEmpty()) return
        val updated = if (_subscribedSubreddits.value.contains(next)) _subscribedSubreddits.value - next else _subscribedSubreddits.value + next
        _subscribedSubreddits.value = updated
        prefs.edit().putStringSet("subscriptions", updated).apply()
        refreshSubscribed(updated.sorted().joinToString("+"))
    }

    /** Subreddits pinned to the TV rail, in the order they were added. */
    private val _pinnedSubreddits = MutableStateFlow(
        prefs.getString("tv_pinned_subreddits", null).orEmpty().split(',').filter { it.isNotEmpty() }
    )
    val pinnedSubreddits: StateFlow<List<String>> = _pinnedSubreddits.asStateFlow()

    fun togglePin(sub: String) {
        val name = sub.trim()
        if (name.isEmpty()) return
        val others = _pinnedSubreddits.value.filterNot { it.equals(name, ignoreCase = true) }
        savePins(if (others.size < _pinnedSubreddits.value.size) others else others + name)
    }

    /** Moves a pin [by] places; does nothing past either end. */
    fun movePin(sub: String, by: Int) {
        val pins = _pinnedSubreddits.value.toMutableList()
        val from = pins.indexOf(sub)
        if (from < 0 || from + by !in pins.indices) return
        pins.add(from + by, pins.removeAt(from))
        savePins(pins)
    }

    private fun savePins(pins: List<String>) {
        _pinnedSubreddits.value = pins
        prefs.edit().putString("tv_pinned_subreddits", pins.joinToString(",")).apply()
    }

    private val watchedIds = prefs.getStringSet("watched_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
    private val watchedOrder: MutableList<String> = try {
        org.json.JSONArray(prefs.getString("watched_order", "[]") ?: "[]").let { arr ->
            (0 until arr.length()).map { arr.getString(it) }.toMutableList()
        }
    } catch (_: Exception) { mutableListOf() }
    private val watchedTitles: MutableMap<String, String> = try {
        val json = prefs.getString("watched_titles", null)
        if (json != null) org.json.JSONObject(json).let { obj ->
            obj.keys().asSequence().associateWith { obj.getString(it) }.toMutableMap()
        } else mutableMapOf()
    } catch (_: Exception) { mutableMapOf() }
    private val watchedPosts: MutableMap<String, RedditPost> = try {
        val json = prefs.getString("watched_posts", null)
        if (json != null) org.json.JSONArray(json).let { arr ->
            (0 until arr.length()).mapNotNull { i -> runCatching { arr.getJSONObject(i).toRedditPost() }.getOrNull() }
                .associateBy { it.id }.toMutableMap()
        } else mutableMapOf()
    } catch (_: Exception) { mutableMapOf() }
    private val _watchedIdsFlow = MutableStateFlow<Set<String>>(watchedIds.toSet())
    val watchedIdsFlow: StateFlow<Set<String>> = _watchedIdsFlow.asStateFlow()
    private val _watchedHistoryFlow = MutableStateFlow<List<RedditPost>>(getWatchedPosts())
    val watchedHistoryFlow: StateFlow<List<RedditPost>> = _watchedHistoryFlow.asStateFlow()

    // Persistence: snapshot on Main (cheap), serialize up to 1000 posts to JSON off Main.
    // A single-threaded dispatcher keeps writes in call order. Declared before the init blocks, which already save.
    private val persistDispatcher = backgroundDispatcher.limitedParallelism(1)

    init {
        // trim to cap on load and prune any orphaned post/title entries
        if (watchedOrder.size > WATCHED_CAP) {
            val trim = watchedOrder.size - WATCHED_CAP
            val removeIds = watchedOrder.take(trim)
            repeat(trim) { watchedOrder.removeAt(0) }
            removeIds.forEach { watchedIds.remove(it); watchedTitles.remove(it); watchedPosts.remove(it) }
            _watchedIdsFlow.value = watchedIds.toSet()
            _watchedHistoryFlow.value = getWatchedPosts()
            saveWatched()
        }
        Log.i("WatchedVM", "loaded ${watchedIds.size} watched IDs")
    }

    // liked posts — same persistence pattern as watched; drives swipe-right + Liked panel
    private val likedIdsSet = prefs.getStringSet("liked_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
    private val likedOrder: MutableList<String> = try {
        org.json.JSONArray(prefs.getString("liked_order", "[]") ?: "[]").let { arr ->
            (0 until arr.length()).map { arr.getString(it) }.toMutableList()
        }
    } catch (_: Exception) { mutableListOf() }
    private val likedPostsMap: MutableMap<String, RedditPost> = try {
        val json = prefs.getString("liked_posts", null)
        if (json != null) org.json.JSONArray(json).let { arr ->
            (0 until arr.length()).mapNotNull { i -> runCatching { arr.getJSONObject(i).toRedditPost() }.getOrNull() }
                .associateBy { it.id }.toMutableMap()
        } else mutableMapOf()
    } catch (_: Exception) { mutableMapOf() }
    private val _likedIdsFlow = MutableStateFlow<Set<String>>(likedIdsSet.toSet())
    val likedIdsFlow: StateFlow<Set<String>> = _likedIdsFlow.asStateFlow()

    init {
        if (likedOrder.size > LIKED_CAP) {
            val trim = likedOrder.size - LIKED_CAP
            val removeIds = likedOrder.take(trim)
            repeat(trim) { likedOrder.removeAt(0) }
            removeIds.forEach { likedIdsSet.remove(it); likedPostsMap.remove(it) }
            saveLiked()
        }
        Log.i("LikedVM", "loaded ${likedIdsSet.size} liked IDs")
    }

    private fun isHidden(id: String) = id in watchedIds || id in likedIdsSet

    fun toggleLike(post: RedditPost) {
        val id = post.id
        if (id in likedIdsSet) {
            likedIdsSet.remove(id)
            likedOrder.remove(id)
            likedPostsMap.remove(id)
        } else {
            likedIdsSet.add(id)
            likedOrder.add(id)
            likedPostsMap[id] = post
            while (likedOrder.size > LIKED_CAP) {
                val oldest = likedOrder.removeAt(0)
                likedIdsSet.remove(oldest)
                likedPostsMap.remove(oldest)
            }
        }
        _likedIdsFlow.value = likedIdsSet.toSet()
        saveLiked()
    }

    fun getLikedPosts(): List<RedditPost> = likedOrder.asReversed().mapNotNull { likedPostsMap[it] }

    private fun saveLiked() {
        val ids = likedIdsSet.toSet()
        val order = likedOrder.toList()
        val posts = likedPostsMap.values.toList()
        viewModelScope.launch(persistDispatcher) {
            prefs.edit()
                .putStringSet("liked_ids", ids)
                .putString("liked_order", org.json.JSONArray(order).toString())
                .putString("liked_posts", org.json.JSONArray().apply { posts.forEach { put(it.toJson()) } }.toString())
                .apply()
        }
    }

    private fun showError(e: Throwable) {
        val msg = e.message ?: "Unknown error"
        // show toast for rate limit so user knows to wait
        if (e is RedditError.RateLimited) {
            Toast.makeText(dataRepository.getContext(), "Rate limited by Reddit. Wait ${e.message?.substringAfter("after ")?.trim()?.removeSuffix("s") ?: ""}s", Toast.LENGTH_LONG).show()
        }
        Log.e("WatchedVM", "error: $msg")
    }

    private data class PagedSubredditCache(val subreddits: List<String>, val after: String?)
    private data class PagedVideoCache(val posts: List<RedditPost>, val after: String?)

    private var searchJob: Job? = null
    private val searchCache = lruMap<String, PagedSubredditCache>(SEARCH_CACHE_MAX)
    // Next-page cursors: null when there are no more pages
    private val _subredditSearchAfter = MutableStateFlow<String?>(null)
    val subredditSearchCursor: StateFlow<String?> = _subredditSearchAfter.asStateFlow()
    private var subredditSearchAfter: String? by _subredditSearchAfter::value
    private val _subredditSearchError = MutableStateFlow<String?>(null)
    val subredditSearchError: StateFlow<String?> = _subredditSearchError.asStateFlow()
    private var currentSubredditSearchQuery: String = ""

    fun searchSubreddits(query: String, immediate: Boolean = false) {
        resetLoadMore("search_subreddits")
        _subredditSearchError.value = null
        _isSubredditSearchingMore.value = false
        val trimmed = query.trim().lowercase().removePrefix("r/")
        if (trimmed.length < 2) { 
            searchJob?.cancel()
            _searchResults.value = emptyList()
            _isSubredditSearching.value = false
            subredditSearchAfter = null
            return 
        }

        currentSubredditSearchQuery = trimmed
        val cached = searchCache[trimmed]
        if (cached != null) {
            searchJob?.cancel()
            _searchResults.value = cached.subreddits
            subredditSearchAfter = cached.after
            _isSubredditSearching.value = false
            return
        }

        _isSubredditSearching.value = true
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (!immediate) {
                delay(300) // Fast 300ms debounce
            }
            try {
                dataRepository.searchSubredditsPaged(trimmed, null).collect { result ->
                    if (result.complete) searchCache[trimmed] = PagedSubredditCache(result.subreddits, result.after)
                    subredditSearchAfter = result.after
                    _searchResults.value = result.subreddits
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
                _searchResults.value = emptyList()
                subredditSearchAfter = null
                _subredditSearchError.value = e.message ?: "Search failed."
            } finally {
                if (isActive) _isSubredditSearching.value = false
            }
        }
    }

    fun loadMoreSubreddits() {
        val query = currentSubredditSearchQuery
        val currentList = _searchResults.value
        val after = subredditSearchAfter ?: return  // no more pages
        if (query.length < 2 || _isSubredditSearchingMore.value || _isSubredditSearching.value || currentList.isEmpty()) return

        loadMoreJobs["search_subreddits"] = viewModelScope.launch {
            _isSubredditSearchingMore.value = true
            try {
                dataRepository.searchSubredditsPaged(query, after).collect { result ->
                    subredditSearchAfter = result.after
                    val updated = (currentList + result.subreddits).distinct()
                    searchCache[query] = PagedSubredditCache(updated, result.after)
                    _searchResults.value = updated
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
                delay(LOAD_MORE_COOLDOWN_MS)
            } finally {
                if (isActive) _isSubredditSearchingMore.value = false
            }
        }
    }

    private var videoSearchJob: Job? = null
    private val videoSearchCache = lruMap<String, PagedVideoCache>(SEARCH_CACHE_MAX)
    private val _videoSearchAfter = MutableStateFlow<String?>(null)
    val videoSearchCursor: StateFlow<String?> = _videoSearchAfter.asStateFlow()
    private var videoSearchAfter: String? by _videoSearchAfter::value
    private val _videoSearchError = MutableStateFlow<String?>(null)
    val videoSearchError: StateFlow<String?> = _videoSearchError.asStateFlow()
    private var currentVideoSearchQuery: String = ""
    private var currentVideoSearchSort: String = "relevance"
    private var currentVideoSearchSubreddit: String? = null
    private var currentVideoSearchMode: String = ""

    fun searchVideos(query: String, sort: String = "relevance", immediate: Boolean = false, subreddit: String? = null) {
        resetLoadMore("search_videos")
        _videoSearchError.value = null
        _isVideoSearchingMore.value = false
        val trimmed = query.trim()
        val cleanSub = subreddit?.trim()?.removePrefix("r/")?.takeIf { it.isNotEmpty() }
        if (trimmed.length < 2) {
            videoSearchJob?.cancel()
            _videoSearchResults.value = emptyList()
            _isVideoSearching.value = false
            videoSearchAfter = null
            return
        }

        currentVideoSearchQuery = trimmed
        currentVideoSearchSort = sort
        currentVideoSearchSubreddit = cleanSub
        currentVideoSearchMode = mediaModeSuffix()

        val cacheKey = (if (cleanSub != null) "$cleanSub:$trimmed:$sort" else "$trimmed:$sort") + mediaModeSuffix()
        val cached = videoSearchCache[cacheKey]
        if (cached != null) {
            videoSearchJob?.cancel()
            _videoSearchResults.value = cached.posts
            videoSearchAfter = cached.after
            _isVideoSearching.value = false
            return
        }

        _isVideoSearching.value = true
        videoSearchJob?.cancel()
        videoSearchJob = viewModelScope.launch {
            if (!immediate) {
                delay(300) // Fast 300ms debounce
            }
            try {
                dataRepository.searchRedditVideosPaged(trimmed, sort, null, cleanSub).collect { result ->
                    videoSearchCache[cacheKey] = PagedVideoCache(result.posts, result.after)
                    videoSearchAfter = result.after
                    _videoSearchResults.value = result.posts
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
                _videoSearchResults.value = emptyList()
                videoSearchAfter = null
                _videoSearchError.value = e.message ?: "Search failed."
            } finally {
                if (isActive) _isVideoSearching.value = false
            }
        }
    }

    fun loadMoreVideos() {
        val query = currentVideoSearchQuery
        val sort = currentVideoSearchSort
        val sub = currentVideoSearchSubreddit
        val currentList = _videoSearchResults.value
        val after = videoSearchAfter ?: return  // no more pages
        if (query.length < 2 || _isVideoSearchingMore.value || _isVideoSearching.value) return
        // The content settings changed since the search: start over instead of mixing both
        if (currentVideoSearchMode != mediaModeSuffix()) return searchVideos(query, sort, immediate = true, subreddit = sub)

        val cacheKey = (if (sub != null) "$sub:$query:$sort" else "$query:$sort") + mediaModeSuffix()

        loadMoreJobs["search_videos"] = viewModelScope.launch {
            _isVideoSearchingMore.value = true
            try {
                dataRepository.searchRedditVideosPaged(query, sort, after, sub).collect { result ->
                    videoSearchAfter = result.after
                    val updated = (currentList + result.posts).distinctBy { it.id }
                    videoSearchCache[cacheKey] = PagedVideoCache(updated, result.after)
                    _videoSearchResults.value = updated
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
                delay(LOAD_MORE_COOLDOWN_MS)
            } finally {
                if (isActive) _isVideoSearchingMore.value = false
            }
        }
    }

    fun setSubredditSearchActive(active: Boolean) {
        _isSubredditSearchActive.value = active
        if (!active) {
            clearSubredditSearch()
        }
    }

    fun searchSubredditVideos(subreddit: String, query: String, sort: String = "relevance", immediate: Boolean = false) {
        resetLoadMore("search_in_subreddit")
        _isSubredditSearchingMore.value = false
        val trimmed = query.trim()
        val cleanSub = subreddit.trim().removePrefix("r/")
        if (trimmed.length < 2 || cleanSub.isEmpty()) {
            inSubredditSearchJob?.cancel()
            _subredditSearchResults.value = emptyList()
            _isSubredditSearching.value = false
            inSubredditSearchAfter = null
            return
        }

        currentInSubredditSearchTarget = cleanSub
        currentInSubredditSearchQuery = trimmed

        val cacheKey = "$cleanSub:$trimmed:$sort" + mediaModeSuffix()
        val cached = inSubredditSearchCache[cacheKey]
        if (cached != null) {
            inSubredditSearchJob?.cancel()
            _subredditSearchResults.value = cached.posts
            inSubredditSearchAfter = cached.after
            _isSubredditSearching.value = false
            return
        }

        inSubredditSearchJob?.cancel()
        inSubredditSearchJob = viewModelScope.launch {
            _isSubredditSearching.value = true
            if (!immediate) {
                delay(600)
            }
            try {
                dataRepository.searchRedditVideosPaged(trimmed, sort, null, cleanSub).collect { result ->
                    inSubredditSearchCache[cacheKey] = PagedVideoCache(result.posts, result.after)
                    inSubredditSearchAfter = result.after
                    _subredditSearchResults.value = result.posts
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
                _subredditSearchResults.value = emptyList()
            } finally {
                if (isActive) _isSubredditSearching.value = false
            }
        }
    }

    fun loadMoreSubredditVideos() {
        val sub = currentInSubredditSearchTarget
        val query = currentInSubredditSearchQuery
        val currentList = _subredditSearchResults.value
        val after = inSubredditSearchAfter ?: return  // no more pages
        if (query.length < 2 || sub.isEmpty() || _isSubredditSearchingMore.value || _isSubredditSearching.value || currentList.isEmpty()) return

        loadMoreJobs["search_in_subreddit"] = viewModelScope.launch {
            _isSubredditSearchingMore.value = true
            try {
                dataRepository.searchRedditVideosPaged(query, "relevance", after, sub).collect { result ->
                    inSubredditSearchAfter = result.after
                    val updated = (currentList + result.posts).distinctBy { it.id }
                    inSubredditSearchCache["$sub:$query:relevance"] = PagedVideoCache(updated, result.after)
                    _subredditSearchResults.value = updated
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
                delay(LOAD_MORE_COOLDOWN_MS)
            } finally {
                if (isActive) _isSubredditSearchingMore.value = false
            }
        }
    }

    fun clearSubredditSearch() {
        resetLoadMore("search_in_subreddit")
        inSubredditSearchJob?.cancel()
        _subredditSearchResults.value = emptyList()
        _isSubredditSearching.value = false
        _isSubredditSearchingMore.value = false
        inSubredditSearchAfter = null
        currentInSubredditSearchQuery = ""
        currentInSubredditSearchTarget = ""
    }

    fun setSort(sort: SortOption) {
        if (currentSort == sort) return
        currentSort = sort
        dataRepository.saveAfterMap(emptyMap(), "explore")
        dataRepository.saveAfterMap(emptyMap(), "subscribed")
        refreshExplore(forceRefresh = true)
        if (subscribedQuery.isNotEmpty()) {
            refreshSubscribed(subscribedQuery, forceRefresh = true)
        }
    }

    private val memoryFeedCache = com.lean.reddittube.util.AdaptiveCacheEngine<String, List<RedditPost>>(
        lowerBound = 16,
        upperBound = 100,
        memoryFraction = 0.10f,
        sizeEstimator = { list -> (list.size * 512L).coerceAtLeast(1024L) }
    )

    // Feed jobs: a refresh cancels the previous refresh and any loadMore of the same feed,
    // so a slow older response cannot overwrite the newer feed.
    private var exploreJob: Job? = null
    private var subscribedJob: Job? = null
    private val loadMoreJobs = mutableMapOf<String, Job>()

    // A failed load keeps its loading flag for LOAD_MORE_COOLDOWN_MS, then clears it: the UI asks again then,
    // not at once. A refresh or a new search cancels the wait.
    private fun resetLoadMore(key: String) {
        loadMoreJobs.remove(key)?.cancel()
        val feed = when (key) { "explore" -> _exploreState; "subscribed" -> _subscribedState; else -> return }
        (feed.value as? MainScreenUiState.Success)?.let { if (it.isLoadingMore) feed.value = it.copy(isLoadingMore = false) }
    }

    // Cursors as they were when a feed was cached: the repository only holds those of the last loaded feed
    private val feedCursors = lruMap<String, Map<String, String?>>(SEARCH_CACHE_MAX)

    /** Id of the newest network load of any feed, see [MainScreenUiState.Success.loadId]. */
    var lastLoadId = 0L
        private set

    /** Every post of a feed's first page is already watched: look on the next pages, a few requests at most. */
    private suspend fun fetchUnseen(query: String, sort: String, feed: String): List<RedditPost> {
        repeat(2) {
            val cursors = dataRepository.getAfterMap(feed)
            if (cursors.values.all { it == null }) return emptyList()
            val page = dataRepository.fetchMoreVideos(query, cursors, sort, feed).first()
            dataRepository.saveAfterMap(page.afterMap, feed)
            // No post and no cursor moved: the page failed to load, which is not "everything watched"
            if (page.posts.isEmpty() && page.afterMap == cursors) throw RedditError.NetworkError("Could not load more videos. Check your connection.")
            val unseen = page.posts.filter { !isHidden(it.id) }.distinctBy { it.id }
            if (unseen.isNotEmpty()) return unseen
        }
        return emptyList()
    }

    /** Returns the load, so that a caller can wait for its end. */
    fun refreshExplore(query: String = exploreQuery, forceRefresh: Boolean = false): Job {
        if (query != exploreQuery) {
            setSubredditSearchActive(false)
        }
        exploreQuery = query
        exploreJob?.cancel()
        resetLoadMore("explore")
        val job = viewModelScope.launch {
            val sortVal = currentSort.value
            val keySort = sortVal + mediaModeSuffix()
            val cacheKey = "explore_${query}_$keySort"
            val cached = (memoryFeedCache[cacheKey] ?: loadExploreCache(query, keySort)).filter { !isHidden(it.id) }.distinctBy { it.id }
            val lastRefresh = lastExploreRefreshTime[cacheKey] ?: 0L
            val isFresh = (System.currentTimeMillis() - lastRefresh) < CACHE_STALE_DURATION_MS

            if (cached.isNotEmpty()) {
                memoryFeedCache[cacheKey] = cached
                dataRepository.saveAfterMap(feedCursors[cacheKey].orEmpty(), "explore")
                _exploreState.value = MainScreenUiState.Success(cached)
                if (!forceRefresh && isFresh) {
                    return@launch
                }
            } else {
                _exploreState.value = MainScreenUiState.Loading
            }
            try {
                dataRepository.fetchRedditVideos(query, sortVal, "explore").collect { posts ->
                    val filtered = posts.filter { !isHidden(it.id) }.distinctBy { it.id }
                        .ifEmpty { fetchUnseen(query, sortVal, "explore") }
                    // A page asked for from the cached list belongs to the old cursors
                    resetLoadMore("explore")
                    if (filtered.isNotEmpty()) {
                        memoryFeedCache[cacheKey] = filtered
                        feedCursors[cacheKey] = dataRepository.getAfterMap("explore")
                        lastExploreRefreshTime[cacheKey] = System.currentTimeMillis()
                        _exploreState.value = MainScreenUiState.Success(filtered, loadId = ++lastLoadId)
                        saveExploreCache(query, keySort, filtered)
                    } else if (_exploreState.value !is MainScreenUiState.Success) { // the cached list, if any, stays as it is now
                        _exploreState.value = MainScreenUiState.Error(
                            RedditError.Unknown("You have watched everything found here. Try another sort or subreddit.")
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RedditError) {
                showError(e)
                if (_exploreState.value !is MainScreenUiState.Success) {
                    _exploreState.value = MainScreenUiState.Error(e)
                }
            } catch (e: Exception) {
                showError(e)
                if (_exploreState.value !is MainScreenUiState.Success) {
                    _exploreState.value = MainScreenUiState.Error(RedditError.Unknown(e.message ?: "Unknown error", e))
                }
            }
        }
        exploreJob = job
        return job
    }

    /** Returns the load, so that a caller can wait for its end. */
    fun refreshSubscribed(query: String, forceRefresh: Boolean = false): Job {
        subscribedQuery = query
        subscribedJob?.cancel()
        resetLoadMore("subscribed")
        val job = viewModelScope.launch {
            if (query.isEmpty()) {
                _subscribedState.value = MainScreenUiState.Error(RedditError.Unknown("No subscribed subreddits. Use the search icon to add subreddits."))
                return@launch
            }
            val sortVal = currentSort.value
            val keySort = sortVal + mediaModeSuffix()
            val cacheKey = "sub_${query}_$keySort"
            val cached = (memoryFeedCache[cacheKey] ?: loadSubscribedCache(query, keySort)).filter { !isHidden(it.id) }.distinctBy { it.id }
            val lastRefresh = lastSubscribedRefreshTime[cacheKey] ?: 0L
            val isFresh = (System.currentTimeMillis() - lastRefresh) < CACHE_STALE_DURATION_MS

            if (cached.isNotEmpty()) {
                memoryFeedCache[cacheKey] = cached
                dataRepository.saveAfterMap(feedCursors[cacheKey].orEmpty(), "subscribed")
                _subscribedState.value = MainScreenUiState.Success(cached)
                if (!forceRefresh && isFresh) {
                    return@launch
                }
            } else {
                _subscribedState.value = MainScreenUiState.Loading
            }
            try {
                dataRepository.fetchRedditVideos(query, sortVal, "subscribed").collect { posts ->
                    val filtered = posts.filter { !isHidden(it.id) }.distinctBy { it.id }
                        .ifEmpty { fetchUnseen(query, sortVal, "subscribed") }
                    // A page asked for from the cached list belongs to the old cursors
                    resetLoadMore("subscribed")
                    if (filtered.isNotEmpty()) {
                        memoryFeedCache[cacheKey] = filtered
                        feedCursors[cacheKey] = dataRepository.getAfterMap("subscribed")
                        lastSubscribedRefreshTime[cacheKey] = System.currentTimeMillis()
                        _subscribedState.value = MainScreenUiState.Success(filtered, loadId = ++lastLoadId)
                        saveSubscribedCache(query, keySort, filtered)
                    } else if (_subscribedState.value !is MainScreenUiState.Success) { // the cached list, if any, stays as it is now
                        _subscribedState.value = MainScreenUiState.Error(
                            RedditError.Unknown("You have watched everything found here. Try another sort or subreddit.")
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RedditError) {
                showError(e)
                if (_subscribedState.value !is MainScreenUiState.Success) {
                    _subscribedState.value = MainScreenUiState.Error(e)
                }
            } catch (e: Exception) {
                showError(e)
                if (_subscribedState.value !is MainScreenUiState.Success) {
                    _subscribedState.value = MainScreenUiState.Error(RedditError.Unknown(e.message ?: "Unknown error", e))
                }
            }
        }
        subscribedJob = job
        return job
    }

    fun loadMore(isExplore: Boolean) {
        val current = if (isExplore) _exploreState.value else _subscribedState.value
        if (current !is MainScreenUiState.Success) return
        if (current.isLoadingMore) return  // already loading
        val query = if (isExplore) exploreQuery else subscribedQuery
        val feed = if (isExplore) "explore" else "subscribed"
        val afterMap = dataRepository.getAfterMap(feed)
        if (afterMap.isNotEmpty() && afterMap.values.all { it == null }) return  // no more pages anywhere

        loadMoreJobs[feed] = viewModelScope.launch {
            // set loading flag
            if (isExplore) {
                _exploreState.value = current.copy(isLoadingMore = true)
            } else {
                _subscribedState.value = current.copy(isLoadingMore = true)
            }
            // Read the live state at the end: a post hidden while the page was loading must stay hidden
            fun liveState() = (if (isExplore) _exploreState else _subscribedState).value as? MainScreenUiState.Success
            fun setLive(state: MainScreenUiState) { if (isExplore) _exploreState.value = state else _subscribedState.value = state }
            try {
                dataRepository.fetchMoreVideos(query, afterMap, currentSort.value, feed).collect { result ->
                    dataRepository.saveAfterMap(result.afterMap, feed)
                    // No post and no cursor moved: the page failed to load
                    if (result.posts.isEmpty() && result.afterMap == afterMap) delay(LOAD_MORE_COOLDOWN_MS)
                    val live = liveState() ?: return@collect
                    val existingIds = live.data.mapTo(HashSet()) { it.id }
                    val newPosts = result.posts
                        .filter { it.id !in existingIds && !isHidden(it.id) }
                        .distinctBy { it.id }
                    setLive(live.copy(data = live.data + newPosts, isLoadingMore = false))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
                delay(LOAD_MORE_COOLDOWN_MS)
                liveState()?.let { setLive(it.copy(isLoadingMore = false)) }
            }
        }
    }

    fun markAsWatched(post: RedditPost) {
        val id = post.id
        watchedIds.add(id)
        watchedOrder.removeAll { it == id }
        watchedOrder.add(id)
        watchedTitles[id] = post.title
        watchedPosts[id] = post
        // trim oldest if over cap
        while (watchedOrder.size > WATCHED_CAP) {
            val oldest = watchedOrder.removeAt(0)
            watchedIds.remove(oldest)
            watchedTitles.remove(oldest)
            watchedPosts.remove(oldest)
        }
        _watchedIdsFlow.value = watchedIds.toSet()
        _watchedHistoryFlow.value = getWatchedPosts()
        saveWatched()
        Log.i("WatchedVM", "markAsWatched $id, total=${watchedIds.size}")
        // don't remove from current list; only filter on next refresh to avoid auto-advance
    }

    fun hidePost(post: RedditPost) {
        markAsWatched(post)
        val exploreCurrent = _exploreState.value
        if (exploreCurrent is MainScreenUiState.Success) {
            val updated = exploreCurrent.data.filterNot { it.id == post.id }
            _exploreState.value = exploreCurrent.copy(data = updated)
        }
        val subCurrent = _subscribedState.value
        if (subCurrent is MainScreenUiState.Success) {
            val updated = subCurrent.data.filterNot { it.id == post.id }
            _subscribedState.value = subCurrent.copy(data = updated)
        }
    }

    private fun saveWatched() {
        val ids = watchedIds.toSet()
        val order = watchedOrder.toList()
        val titles = watchedTitles.toMap()
        val posts = watchedPosts.values.toList()
        viewModelScope.launch(persistDispatcher) {
            prefs.edit()
                .putStringSet("watched_ids", ids)
                .putString("watched_order", org.json.JSONArray(order).toString())
                .putString("watched_titles", org.json.JSONObject(titles).toString())
                .putString("watched_posts", org.json.JSONArray().apply { posts.forEach { put(it.toJson()) } }.toString())
                .apply()
        }
    }

    fun getWatchedPosts(): List<RedditPost> {
        return watchedOrder.asReversed().mapNotNull { id ->
            watchedPosts[id] ?: watchedTitles[id]?.let { RedditPost(id, it, "", "", 0, "", "", "", "", "") }
        }
    }

    fun clearWatchedHistory() {
        watchedIds.clear()
        watchedOrder.clear()
        watchedTitles.clear()
        watchedPosts.clear()
        _watchedIdsFlow.value = emptySet()
        _watchedHistoryFlow.value = emptyList()
        saveWatched()
    }

    fun fetchComments(subreddit: String, postId: String): Flow<List<RedditComment>> {
        return dataRepository.fetchPostComments(subreddit, postId)
    }

    /** Feeds parsed under another media mode or content setting hold other posts, so their caches are kept apart. */
    private fun mediaModeSuffix() = com.lean.reddittube.data.MediaMode.cacheSuffix(com.lean.reddittube.data.MediaMode.get(dataRepository.getContext())) +
        (if (prefs.getBoolean("pref_unrestricted_nsfw", true)) "" else "_sfw")

    private fun saveExploreCache(query: String, sort: String, posts: List<RedditPost>) =
        saveFeedCache("explore_cache_${query}_$sort", posts)

    private suspend fun loadExploreCache(query: String, sort: String): List<RedditPost> =
        loadFeedCache("explore_cache_${query}_$sort")

    private fun saveSubscribedCache(query: String, sort: String, posts: List<RedditPost>) =
        saveFeedCache("subscribed_cache_${query}_$sort", posts)

    // Every visited feed (subreddit x sort) used to add a key forever, and SharedPreferences keeps
    // the whole file in memory and rewrites it on each apply(): track keys and drop the oldest.
    private fun saveFeedCache(key: String, posts: List<RedditPost>) {
        val snapshot = posts.take(60)
        viewModelScope.launch(persistDispatcher) {
            val arr = org.json.JSONArray().apply { snapshot.forEach { put(it.toJson()) } }
            // First run with tracking: adopt the untracked keys older versions left behind
            val known = if (prefs.contains(FEED_CACHE_KEYS)) runCatching {
                org.json.JSONArray(prefs.getString(FEED_CACHE_KEYS, "[]") ?: "[]").let { a -> (0 until a.length()).map { a.getString(it) } }
            }.getOrDefault(emptyList()) else prefs.all.keys.filter { it.startsWith("explore_cache_") || it.startsWith("subscribed_cache_") }
            val keys = known.filter { it != key } + key
            val evicted = keys.dropLast(FEED_CACHE_KEEP)
            val editor = prefs.edit()
                .putString(key, arr.toString())
                .putString(FEED_CACHE_KEYS, org.json.JSONArray(keys.takeLast(FEED_CACHE_KEEP)).toString())
            evicted.forEach { editor.remove(it) }
            editor.apply()
        }
    }

    private suspend fun loadFeedCache(key: String): List<RedditPost> = withContext(backgroundDispatcher) {
        val str = prefs.getString(key, null) ?: return@withContext emptyList()
        try {
            val arr = org.json.JSONArray(str)
            (0 until arr.length()).mapNotNull { arr.getJSONObject(it).toRedditPost() }.distinctBy { it.id }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun loadSubscribedCache(query: String, sort: String): List<RedditPost> =
        loadFeedCache("subscribed_cache_${query}_$sort")

}
