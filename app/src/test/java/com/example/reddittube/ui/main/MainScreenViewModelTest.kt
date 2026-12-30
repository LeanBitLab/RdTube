package com.lean.reddittube.ui.main

import android.content.Context
import android.content.SharedPreferences
import com.lean.reddittube.data.DataRepository
import com.lean.reddittube.data.FetchMoreResult
import com.lean.reddittube.data.RedditError
import com.lean.reddittube.data.RedditPost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

class FakeRepository(
    private val fetchResult: () -> Flow<List<RedditPost>> = { flowOf(emptyList()) },
    private val searchResult: () -> Flow<List<String>> = { flowOf(emptyList()) },
    private val fetchMoreResult: () -> Flow<FetchMoreResult> = { flowOf(FetchMoreResult(emptyList(), emptyMap())) },
    private val afterMap: () -> Map<String, String?> = { emptyMap() },
    private val onSaveAfterMap: (Map<String, String?>) -> Unit = {},
    private val videoSearchResult: (String, String) -> Flow<com.lean.reddittube.data.SearchVideosResult> = { _, _ -> flowOf(com.lean.reddittube.data.SearchVideosResult(emptyList(), null)) },
    private val videoSearchResultWithSub: ((String, String, String?) -> Flow<com.lean.reddittube.data.SearchVideosResult>)? = null,
    // (query, after): for paging tests
    private val videoPage: ((String, String?) -> Flow<com.lean.reddittube.data.SearchVideosResult>)? = null,
    private val subredditPage: ((String, String?) -> Flow<com.lean.reddittube.data.SearchSubredditsResult>)? = null
) : DataRepository {
    val mockPrefs: SharedPreferences = Mockito.mock(SharedPreferences::class.java).also { prefs ->
        Mockito.`when`(prefs.getStringSet(Mockito.any(), Mockito.any())).thenReturn(emptySet())
        Mockito.`when`(prefs.getString(Mockito.any(), Mockito.any())).thenReturn(null)
        Mockito.`when`(prefs.getLong(Mockito.any(), Mockito.anyLong())).thenReturn(0L)
        val editor = Mockito.mock(SharedPreferences.Editor::class.java)
        Mockito.`when`(editor.putStringSet(Mockito.any(), Mockito.any())).thenReturn(editor)
        Mockito.`when`(editor.putString(Mockito.any(), Mockito.any())).thenReturn(editor)
        Mockito.`when`(editor.putLong(Mockito.any(), Mockito.anyLong())).thenReturn(editor)
        Mockito.`when`(editor.remove(Mockito.any())).thenReturn(editor)
        Mockito.`when`(editor.commit()).thenReturn(true)
        Mockito.`when`(prefs.edit()).thenReturn(editor)
    }
    private val mockContext: Context = Mockito.mock(Context::class.java).also { ctx ->
        Mockito.`when`(ctx.getSharedPreferences(Mockito.any(), Mockito.anyInt())).thenReturn(mockPrefs)
        Mockito.`when`(ctx.applicationContext).thenReturn(ctx)
    }
    override fun getContext(): Context = mockContext
    override fun fetchRedditVideos(subreddits: String, sort: String, feed: String) = fetchResult()
    override fun searchSubreddits(query: String) = searchResult()
    override fun searchSubredditsPaged(query: String, after: String?): Flow<com.lean.reddittube.data.SearchSubredditsResult> = subredditPage?.invoke(query, after) ?: kotlinx.coroutines.flow.flow {
        searchResult().collect { emit(com.lean.reddittube.data.SearchSubredditsResult(it, null)) }
    }
    override fun searchRedditVideos(query: String, sort: String, subreddit: String?) = flowOf(emptyList<RedditPost>())
    override fun searchRedditVideosPaged(query: String, sort: String, after: String?, subreddit: String?): Flow<com.lean.reddittube.data.SearchVideosResult> =
        videoPage?.invoke(query, after) ?: videoSearchResultWithSub?.invoke(query, sort, subreddit) ?: videoSearchResult(query, sort)
    override fun fetchMoreVideos(subreddits: String, afterMap: Map<String, String?>, sort: String, feed: String) = fetchMoreResult()
    override fun fetchPostComments(subreddit: String, postId: String): Flow<List<com.lean.reddittube.data.RedditComment>> = flowOf(emptyList())
    override fun getAfterMap(feed: String): Map<String, String?> = afterMap()
    override fun saveAfterMap(map: Map<String, String?>, feed: String) = onSaveAfterMap(map)
}

class MainScreenViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state is Loading`() = runTest(testDispatcher) {
        val repo = FakeRepository()
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        assert(viewModel.exploreState.value is MainScreenUiState.Loading)
        assert(viewModel.subscribedState.value is MainScreenUiState.Loading)
    }

    @Test
    fun `refreshExplore emits Success when data is fetched`() = runTest(testDispatcher) {
        val posts = listOf(
            RedditPost("1", "Test Video", "test", "author", 100, "/r/test/1", "url", "url", "", "")
        )
        val repo = FakeRepository(fetchResult = { flowOf(posts) })
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.exploreState.value
        assert(state is MainScreenUiState.Success) { "Expected Success, got $state" }
        assert((state as MainScreenUiState.Success).data.size == 1)
    }

    @Test
    fun `refreshExplore emits Error when repository throws`() = runTest(testDispatcher) {
        val repo = FakeRepository(fetchResult = { flow { throw RedditError.NetworkError("Timeout") } })
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.exploreState.value
        assert(state is MainScreenUiState.Error) { "Expected Error, got $state" }
        assert((state as MainScreenUiState.Error).throwable is RedditError.NetworkError)
    }

    @Test
    fun `refreshSubscribed with empty query shows error`() = runTest(testDispatcher) {
        val repo = FakeRepository()
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshSubscribed("")
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.subscribedState.value
        assert(state is MainScreenUiState.Error) { "Expected Error for empty query, got $state" }
    }

    @Test
    fun `refreshExplore filters out watched videos`() = runTest(testDispatcher) {
        val repo = FakeRepository(
            fetchResult = {
                flowOf(listOf(
                    RedditPost("existing_id", "Old Video", "test", "author", 100, "/r/test/1", "url", "url", "", ""),
                    RedditPost("new_id", "New Video", "test", "author2", 50, "/r/test/2", "url", "url", "", "")
                ))
            }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        val existing = RedditPost("existing_id", "Old Video", "test", "author", 100, "/r/test/1", "url", "url", "", "")
        viewModel.markAsWatched(existing)
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.exploreState.value
        assert(state is MainScreenUiState.Success)
        assert((state as MainScreenUiState.Success).data.size == 1)
        assert((state).data[0].id == "new_id")
    }

    @Test
    fun `loadMore does nothing when no more pages`() = runTest(testDispatcher) {
        val repo = FakeRepository(
            fetchResult = { flowOf(emptyList()) },
            afterMap = { mapOf("shorts" to null, "TikTokCringe" to null) }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.loadMore(true)
        testDispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun `searchSubreddits emits empty list for short queries`() = runTest(testDispatcher) {
        val repo = FakeRepository()
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.searchSubreddits("a")
        assert(viewModel.searchResults.value.isEmpty())
        assert(!viewModel.isSubredditSearching.value)
    }

    @Test
    fun `searchSubreddits updates searchResults and toggles isSubredditSearching`() = runTest(testDispatcher) {
        val repo = FakeRepository(
            searchResult = { flowOf(listOf("gaming", "games")) }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.searchSubreddits("gam", immediate = true)
        testDispatcher.scheduler.advanceUntilIdle()

        assert(!viewModel.isSubredditSearching.value)
        val results = viewModel.searchResults.value
        assert(results.size == 2)
        assert(results == listOf("gaming", "games"))
    }

    @Test
    fun `refreshExplore deduplicates duplicate post IDs from repository`() = runTest(testDispatcher) {
        val posts = listOf(
            RedditPost("dup_1", "Dup 1", "test", "author", 100, "/r/test/1", "url", "url", "", ""),
            RedditPost("dup_1", "Dup 1 Copy", "test", "author", 100, "/r/test/1", "url", "url", "", ""),
            RedditPost("unique_2", "Unique 2", "test", "author2", 50, "/r/test/2", "url", "url", "", "")
        )
        val repo = FakeRepository(fetchResult = { flowOf(posts) })
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.exploreState.value
        assert(state is MainScreenUiState.Success)
        val data = (state as MainScreenUiState.Success).data
        assert(data.size == 2)
        assert(data.map { it.id } == listOf("dup_1", "unique_2"))
    }

    @Test
    fun `loadMore deduplicates duplicate post IDs in fetchMore results`() = runTest(testDispatcher) {
        val initialPosts = listOf(
            RedditPost("id_1", "Initial 1", "test", "author", 100, "/r/test/1", "url", "url", "", "")
        )
        val morePosts = listOf(
            RedditPost("id_2", "More 2", "test", "author", 80, "/r/test/2", "url", "url", "", ""),
            RedditPost("id_2", "More 2 Dup", "test", "author", 80, "/r/test/2", "url", "url", "", ""),
            RedditPost("id_3", "More 3", "test", "author", 60, "/r/test/3", "url", "url", "", "")
        )
        val repo = FakeRepository(
            fetchResult = { flowOf(initialPosts) },
            fetchMoreResult = { flowOf(FetchMoreResult(morePosts, mapOf("test" to "t3_after"))) },
            afterMap = { mapOf("test" to "t3_init") }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.loadMore(true)
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.exploreState.value
        assert(state is MainScreenUiState.Success)
        val data = (state as MainScreenUiState.Success).data
        assert(data.size == 3)
        assert(data.map { it.id } == listOf("id_1", "id_2", "id_3"))
    }

    @Test
    fun `post hidden while loadMore runs stays hidden`() = runTest(testDispatcher) {
        val first = RedditPost("id_1", "Initial 1", "test", "author", 100, "/r/test/1", "url", "url", "", "")
        val second = RedditPost("id_2", "Initial 2", "test", "author", 90, "/r/test/2", "url", "url", "", "")
        val more = RedditPost("id_3", "More 3", "test", "author", 60, "/r/test/3", "url", "url", "", "")
        val repo = FakeRepository(
            fetchResult = { flowOf(listOf(first, second)) },
            fetchMoreResult = { flow { kotlinx.coroutines.delay(1000); emit(FetchMoreResult(listOf(more), mapOf("test" to "t3_after"))) } },
            afterMap = { mapOf("test" to "t3_init") }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.loadMore(true)
        testDispatcher.scheduler.advanceTimeBy(500)
        viewModel.hidePost(first)
        testDispatcher.scheduler.advanceUntilIdle()

        val data = (viewModel.exploreState.value as MainScreenUiState.Success).data
        assert(data.map { it.id } == listOf("id_2", "id_3")) { "got ${data.map { it.id }}" }
    }

    @Test
    fun `searchVideos queries repository with sort and updates videoSearchResults`() = runTest(testDispatcher) {
        val searchPost = RedditPost("search_1", "Found Video", "searchsub", "author", 50, "/r/s/1", "url", "url", "", "")
        var requestedSort = ""
        val repo = FakeRepository(
            videoSearchResult = { query, sort ->
                requestedSort = sort
                flowOf(com.lean.reddittube.data.SearchVideosResult(listOf(searchPost), "cursor_1"))
            }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.searchVideos("cats", sort = "top&t=day", immediate = true)
        testDispatcher.scheduler.advanceUntilIdle()

        assert(requestedSort == "top&t=day")
        val results = viewModel.videoSearchResults.value
        assert(results.size == 1)
        assert(results.first().id == "search_1")
    }

    @Test
    fun `searchVideos with subreddit scopes search to subreddit`() = runTest(testDispatcher) {
        val searchPost = RedditPost("sub_1", "Sub Video", "gaming", "author", 50, "/r/gaming/1", "url", "url", "", "")
        var capturedSub: String? = null
        val repo = FakeRepository(
            videoSearchResultWithSub = { query, sort, sub ->
                capturedSub = sub
                flowOf(com.lean.reddittube.data.SearchVideosResult(listOf(searchPost), "cursor_sub"))
            }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.searchVideos("zelda", sort = "hot", immediate = true, subreddit = "gaming")
        testDispatcher.scheduler.advanceUntilIdle()

        assert(capturedSub == "gaming")
        val results = viewModel.videoSearchResults.value
        assert(results.size == 1)
        assert(results.first().id == "sub_1")
    }

    @Test
    fun `searchSubredditVideos queries repository and updates subredditSearchResults`() = runTest(testDispatcher) {
        val searchPost = RedditPost("sub_vid_1", "Subreddit Cat", "funny", "author", 80, "/r/funny/1", "url", "url", "", "")
        val repo = FakeRepository(
            videoSearchResult = { query, _ ->
                flowOf(com.lean.reddittube.data.SearchVideosResult(listOf(searchPost), "after_1"))
            }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.setSubredditSearchActive(true)
        assert(viewModel.isSubredditSearchActive.value)

        viewModel.searchSubredditVideos("funny", "cat", immediate = true)
        testDispatcher.scheduler.advanceUntilIdle()

        val results = viewModel.subredditSearchResults.value
        assert(results.size == 1)
        assert(results.first().id == "sub_vid_1")

        viewModel.setSubredditSearchActive(false)
        assert(!viewModel.isSubredditSearchActive.value)
        assert(viewModel.subredditSearchResults.value.isEmpty())
    }

    @Test
    fun `markAsWatched orders newest first and bumps re-watched post`() = runTest(testDispatcher) {
        val repo = FakeRepository()
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        val post1 = RedditPost("p1", "First", "sub", "author", 10, "/r/sub/1", "url", "url", "", "")
        val post2 = RedditPost("p2", "Second", "sub", "author", 20, "/r/sub/2", "url", "url", "", "")

        viewModel.markAsWatched(post1)
        viewModel.markAsWatched(post2)

        var watched = viewModel.getWatchedPosts()
        assert(watched.size == 2)
        assert(watched[0].id == "p2")
        assert(watched[1].id == "p1")
        assert(viewModel.watchedHistoryFlow.value.map { it.id } == listOf("p2", "p1"))

        // Re-watching post1 should bump it to the front and emit on watchedHistoryFlow
        viewModel.markAsWatched(post1)
        watched = viewModel.getWatchedPosts()
        assert(watched.size == 2)
        assert(watched[0].id == "p1")
        assert(watched[1].id == "p2")
        assert(viewModel.watchedHistoryFlow.value.map { it.id } == listOf("p1", "p2"))

        viewModel.clearWatchedHistory()
        assert(viewModel.watchedHistoryFlow.value.isEmpty())
    }

    @Test
    fun `pins keep their order, ignore case and are saved`() = runTest(testDispatcher) {
        val repo = FakeRepository()
        Mockito.`when`(repo.mockPrefs.getString(Mockito.eq("tv_pinned_subreddits"), Mockito.any())).thenReturn("videos,Aww")
        val vm = MainScreenViewModel(repo, testDispatcher)
        assertEquals(listOf("videos", "Aww"), vm.pinnedSubreddits.value)
        vm.togglePin("gifs")
        assertEquals(listOf("videos", "Aww", "gifs"), vm.pinnedSubreddits.value)
        vm.togglePin("aww")
        assertEquals(listOf("videos", "gifs"), vm.pinnedSubreddits.value)
        vm.togglePin(" ")
        assertEquals(listOf("videos", "gifs"), vm.pinnedSubreddits.value)
        Mockito.verify(repo.mockPrefs.edit()).putString("tv_pinned_subreddits", "videos,gifs")
    }

    @Test
    fun `movePin swaps places, stops at the ends and is saved`() = runTest(testDispatcher) {
        val repo = FakeRepository()
        Mockito.`when`(repo.mockPrefs.getString(Mockito.eq("tv_pinned_subreddits"), Mockito.any())).thenReturn("a,b,c")
        val vm = MainScreenViewModel(repo, testDispatcher)
        vm.movePin("a", -1)
        vm.movePin("c", 1)
        vm.movePin("gone", 1)
        assertEquals(listOf("a", "b", "c"), vm.pinnedSubreddits.value)
        vm.movePin("c", -1)
        assertEquals(listOf("a", "c", "b"), vm.pinnedSubreddits.value)
        vm.movePin("a", 1)
        assertEquals(listOf("c", "a", "b"), vm.pinnedSubreddits.value)
        Mockito.verify(repo.mockPrefs.edit()).putString("tv_pinned_subreddits", "c,a,b")
    }

    @Test
    fun `toggleLike orders newest first`() = runTest(testDispatcher) {
        val repo = FakeRepository()
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        val post1 = RedditPost("like_1", "First Liked", "sub", "author", 10, "/r/sub/1", "url", "url", "", "")
        val post2 = RedditPost("like_2", "Second Liked", "sub", "author", 20, "/r/sub/2", "url", "url", "", "")

        viewModel.toggleLike(post1)
        viewModel.toggleLike(post2)

        val liked = viewModel.getLikedPosts()
        assert(liked.size == 2)
        assert(liked[0].id == "like_2")
        assert(liked[1].id == "like_1")
    }

    private fun post(id: String) = RedditPost(id, id, "test", "author", 1, "/r/test/$id", "url", "url", "", "")
    private fun videos(after: String?, vararg ids: String) = com.lean.reddittube.data.SearchVideosResult(ids.map { post(it) }, after)
    private fun subs(after: String?, vararg names: String) = com.lean.reddittube.data.SearchSubredditsResult(names.toList(), after)

    @Test
    fun `search paging stops when the cursor is null`() = runTest(testDispatcher) {
        val videoCursors = mutableListOf<String?>()
        val subCursors = mutableListOf<String?>()
        val repo = FakeRepository(
            videoPage = { _, after -> videoCursors.add(after); flowOf(if (after == null) videos("c1", "v1") else videos(null, "v2")) },
            subredditPage = { _, after -> subCursors.add(after); flowOf(if (after == null) subs("s1", "cats") else subs(null, "dogs")) }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.searchVideos("cats", immediate = true)
        viewModel.searchSubreddits("cats", immediate = true)
        testDispatcher.scheduler.advanceUntilIdle()
        repeat(3) {
            viewModel.loadMoreVideos()
            viewModel.loadMoreSubreddits()
            testDispatcher.scheduler.advanceUntilIdle()
        }

        assert(videoCursors == listOf(null, "c1")) { "got $videoCursors" }
        assert(subCursors == listOf(null, "s1")) { "got $subCursors" }
        assert(viewModel.videoSearchResults.value.map { it.id } == listOf("v1", "v2"))
        assert(viewModel.searchResults.value == listOf("cats", "dogs"))
    }

    @Test
    fun `failed loadMore waits before the next try and a refresh clears the wait`() = runTest(testDispatcher) {
        var calls = 0
        val cursors = mapOf<String, String?>("test" to "t3_a")
        val repo = FakeRepository(
            fetchResult = { flowOf(listOf(post("id_1"))) },
            fetchMoreResult = { calls++; flowOf(FetchMoreResult(emptyList(), cursors)) },
            afterMap = { cursors }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshExplore()
        testDispatcher.scheduler.runCurrent()

        repeat(3) { viewModel.loadMore(true); testDispatcher.scheduler.runCurrent() }
        assert(calls == 1) { "retried at once: $calls" }
        fun loading() = (viewModel.exploreState.value as MainScreenUiState.Success).isLoadingMore
        assert(loading())

        // The flag clearing after the wait is what makes the UI ask again without a scroll
        testDispatcher.scheduler.advanceTimeBy(60_000)
        assert(!loading())
        viewModel.loadMore(true)
        testDispatcher.scheduler.runCurrent()
        assert(calls == 2) { "no retry after the wait: $calls" }

        viewModel.refreshExplore()
        testDispatcher.scheduler.runCurrent()
        viewModel.loadMore(true)
        testDispatcher.scheduler.runCurrent()
        assert(calls == 3) { "refresh did not clear the wait: $calls" }
    }

    @Test
    fun `loadMore without video posts continues when the cursor moved`() = runTest(testDispatcher) {
        var cursors = mapOf<String, String?>("test" to "0")
        var calls = 0
        val repo = FakeRepository(
            fetchResult = { flowOf(listOf(post("id_1"))) },
            fetchMoreResult = { calls++; flowOf(FetchMoreResult(emptyList(), mapOf("test" to "$calls"))) },
            afterMap = { cursors },
            onSaveAfterMap = { cursors = it }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshExplore()
        testDispatcher.scheduler.runCurrent()
        repeat(2) { viewModel.loadMore(true); testDispatcher.scheduler.runCurrent() }
        assert(calls == 2) { "got $calls" }
    }

    @Test
    fun `failed search loadMore keeps its cursor and waits`() = runTest(testDispatcher) {
        val cursors = mutableListOf<String?>()
        val repo = FakeRepository(videoPage = { _, after ->
            cursors.add(after)
            if (after == null) flowOf(videos("c1", "v1")) else flow { throw RedditError.NetworkError("Timeout") }
        })
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.searchVideos("cats", immediate = true)
        testDispatcher.scheduler.runCurrent()
        repeat(3) { viewModel.loadMoreVideos(); testDispatcher.scheduler.runCurrent() }
        assert(cursors == listOf(null, "c1")) { "got $cursors" }

        testDispatcher.scheduler.advanceTimeBy(60_000)
        viewModel.loadMoreVideos()
        testDispatcher.scheduler.runCurrent()
        assert(cursors == listOf(null, "c1", "c1")) { "got $cursors" }
        assert(viewModel.videoSearchResults.value.map { it.id } == listOf("v1"))
    }

    @Test
    fun `incomplete subreddit search is not cached`() = runTest(testDispatcher) {
        var calls = 0
        val repo = FakeRepository(subredditPage = { _, _ -> calls++; flowOf(subs(null, "cats").copy(complete = calls > 1)) })
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        repeat(3) {
            viewModel.searchSubreddits("cats", immediate = true)
            testDispatcher.scheduler.advanceUntilIdle()
        }
        assert(calls == 2) { "got $calls" }
    }

    @Test
    fun `returning to a cached feed restores its own cursors`() = runTest(testDispatcher) {
        val loaded = ArrayDeque(listOf(mapOf<String, String?>("default" to "t3_d"), mapOf<String, String?>("funny" to null)))
        var cursors = emptyMap<String, String?>()
        val repo = FakeRepository(
            fetchResult = { cursors = loaded.removeFirst(); flowOf(listOf(post("id_1"))) },
            afterMap = { cursors },
            onSaveAfterMap = { cursors = it }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        listOf(MainScreenViewModel.DEFAULT_EXPLORE_FEED, "funny", MainScreenViewModel.DEFAULT_EXPLORE_FEED).forEach {
            viewModel.refreshExplore(it)
            testDispatcher.scheduler.advanceUntilIdle()
        }
        assert(loaded.isEmpty())
        assert(cursors == mapOf<String, String?>("default" to "t3_d")) { "got $cursors" }
    }

    @Test
    fun `an old search page does not overwrite a newer search`() = runTest(testDispatcher) {
        val repo = FakeRepository(
            videoPage = { query, after ->
                flow { if (after != null) kotlinx.coroutines.delay(5000); emit(videos("c_$query", "${query}_$after")) }
            },
            subredditPage = { query, after ->
                flow { if (after != null) kotlinx.coroutines.delay(5000); emit(subs("c_$query", "${query}_$after")) }
            }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.searchVideos("cats", immediate = true)
        viewModel.searchSubreddits("cats", immediate = true)
        testDispatcher.scheduler.runCurrent()
        viewModel.loadMoreVideos()
        viewModel.loadMoreSubreddits()
        testDispatcher.scheduler.runCurrent()
        assert(viewModel.isVideoSearchingMore.value && viewModel.isSubredditSearchingMore.value)

        viewModel.searchVideos("dogs", immediate = true)
        viewModel.searchSubreddits("dogs", immediate = true)
        testDispatcher.scheduler.advanceUntilIdle()

        assert(viewModel.videoSearchResults.value.map { it.id } == listOf("dogs_null"))
        assert(viewModel.searchResults.value == listOf("dogs_null"))
        assert(!viewModel.isVideoSearchingMore.value && !viewModel.isSubredditSearchingMore.value)
    }

    @Test
    fun `hidden post does not come back from the memory feed cache`() = runTest(testDispatcher) {
        var fetches = 0
        val repo = FakeRepository(fetchResult = { fetches++; flowOf(listOf(post("id_1"), post("id_2"))) })
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.hidePost(post("id_1"))
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()

        assert(fetches == 1) { "expected the cached feed" }
        val data = (viewModel.exploreState.value as MainScreenUiState.Success).data
        assert(data.map { it.id } == listOf("id_2")) { "got ${data.map { it.id }}" }
    }

    /** Repository whose first page holds only the watched post "seen"; more pages come from [more]. */
    private fun watchedFirstPage(cursor: String?, more: () -> FetchMoreResult): FakeRepository {
        var cursors: Map<String, String?> = mapOf("test" to cursor)
        return FakeRepository(
            fetchResult = { flowOf(listOf(post("seen"))) },
            fetchMoreResult = { flowOf(more()) },
            afterMap = { cursors },
            onSaveAfterMap = { cursors = it }
        )
    }

    @Test
    fun `a fully watched first page continues on the next page`() = runTest(testDispatcher) {
        val viewModel = MainScreenViewModel(watchedFirstPage("c1") { FetchMoreResult(listOf(post("new")), mapOf("test" to null)) }, testDispatcher)
        viewModel.markAsWatched(post("seen"))
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.exploreState.value
        assert((state as? MainScreenUiState.Success)?.data?.map { it.id } == listOf("new")) { "got $state" }
    }

    @Test
    fun `a fully watched feed is an error, after a limited number of pages`() = runTest(testDispatcher) {
        for ((cursor, expectedPages) in listOf(null to 0, "c1" to 2)) {
            var pages = 0
            val viewModel = MainScreenViewModel(
                watchedFirstPage(cursor) { pages++; FetchMoreResult(listOf(post("seen")), mapOf("test" to "c$pages")) }, testDispatcher
            )
            viewModel.markAsWatched(post("seen"))
            viewModel.refreshExplore()
            testDispatcher.scheduler.advanceUntilIdle()

            assert(viewModel.exploreState.value is MainScreenUiState.Error) { "got ${viewModel.exploreState.value}" }
            assert(pages == expectedPages) { "asked for $pages pages, expected $expectedPages" }
        }
    }

    @Test
    fun `a failed next page is not reported as everything watched`() = runTest(testDispatcher) {
        val viewModel = MainScreenViewModel(watchedFirstPage("c1") { FetchMoreResult(emptyList(), mapOf("test" to "c1")) }, testDispatcher)
        viewModel.markAsWatched(post("seen"))
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.exploreState.value
        assert((state as? MainScreenUiState.Error)?.throwable is RedditError.NetworkError) { "got $state" }
    }

    @Test
    fun `only a network load gets a new load id`() = runTest(testDispatcher) {
        val viewModel = MainScreenViewModel(FakeRepository(fetchResult = { flowOf(listOf(post("a"), post("b"))) }), testDispatcher)
        fun loadId() = (viewModel.exploreState.value as MainScreenUiState.Success).loadId
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()
        val first = loadId()
        assert(first == viewModel.lastLoadId && first > 0) { "got $first" }

        viewModel.hidePost(post("a"))
        assert(loadId() == first) { "hiding a post is not a load" }

        viewModel.refreshExplore(forceRefresh = true)
        testDispatcher.scheduler.advanceUntilIdle()
        assert(loadId() > first) { "got ${loadId()}" }
    }

    @Test
    fun `a failed video search reports the error and the next search clears it`() = runTest(testDispatcher) {
        val repo = FakeRepository(videoPage = { query, _ ->
            if (query == "cats") flow { throw RedditError.NetworkError("Timeout") } else flowOf(videos(null, "v1"))
        })
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.searchVideos("cats", immediate = true)
        testDispatcher.scheduler.advanceUntilIdle()
        assert(viewModel.videoSearchError.value != null)

        viewModel.searchVideos("dogs", immediate = true)
        testDispatcher.scheduler.advanceUntilIdle()
        assert(viewModel.videoSearchError.value == null)
        assert(viewModel.videoSearchResults.value.map { it.id } == listOf("v1"))
    }

    @Test
    fun `an empty search page with a cursor can load further`() = runTest(testDispatcher) {
        val repo = FakeRepository(videoPage = { _, after -> flowOf(if (after == null) videos("c1") else videos(null, "v1")) })
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.searchVideos("cats", immediate = true)
        testDispatcher.scheduler.advanceUntilIdle()
        assert(viewModel.videoSearchCursor.value == "c1")

        viewModel.loadMoreVideos()
        testDispatcher.scheduler.advanceUntilIdle()
        assert(viewModel.videoSearchResults.value.map { it.id } == listOf("v1"))
        assert(viewModel.videoSearchCursor.value == null)
    }

    @Test
    fun `recent searches keep their order and the old set is still read`() {
        val prefs = Mockito.mock(SharedPreferences::class.java)
        Mockito.`when`(prefs.getStringSet(Mockito.eq("search_history"), Mockito.any())).thenReturn(setOf("old"))
        assert(readSearchHistory(prefs) == listOf("old"))

        Mockito.`when`(prefs.getString(Mockito.eq("search_history_list"), Mockito.any())).thenReturn("""["zebra","ant","moth"]""")
        assert(readSearchHistory(prefs) == listOf("zebra", "ant", "moth"))
    }

    @Test
    fun `a page asked for during a refresh does not join the fresh list`() = runTest(testDispatcher) {
        var fetches = 0
        val repo = FakeRepository(
            fetchResult = { val first = fetches++ == 0; flow { if (first) emit(listOf(post("old"))) else { kotlinx.coroutines.delay(1_000); emit(listOf(post("fresh"))) } } },
            fetchMoreResult = { flow { kotlinx.coroutines.delay(5_000); emit(FetchMoreResult(listOf(post("old_page")), mapOf("test" to "x"))) } }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.refreshExplore(forceRefresh = true)
        testDispatcher.scheduler.advanceTimeBy(500)
        viewModel.loadMore(true)
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.exploreState.value as MainScreenUiState.Success
        assert(state.data.map { it.id } == listOf("fresh") && !state.isLoadingMore) { "got $state" }
    }

    @Test
    fun `a page asked for while a refresh looks for unseen posts does not join the fresh list`() = runTest(testDispatcher) {
        var fetches = 0
        var pages = 0
        val repo = FakeRepository(
            afterMap = { mapOf("test" to "start") },
            fetchResult = { val first = fetches++ == 0; flow { emit(listOf(post(if (first) "old" else "hidden"))) } },
            fetchMoreResult = {
                val unseen = pages++ == 0
                flow {
                    kotlinx.coroutines.delay(if (unseen) 1_000 else 5_000)
                    emit(FetchMoreResult(listOf(post(if (unseen) "fresh" else "old_page")), mapOf("test" to "x$unseen")))
                }
            }
        )
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.hidePost(post("hidden"))
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.refreshExplore(forceRefresh = true)
        testDispatcher.scheduler.advanceTimeBy(500)
        viewModel.loadMore(true)
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.exploreState.value as MainScreenUiState.Success
        assert(pages == 2) { "pages $pages" }
        assert(state.data.map { it.id } == listOf("fresh") && !state.isLoadingMore) { "got $state" }
    }

    @Test
    fun `a post hidden during a refresh that finds nothing new stays hidden`() = runTest(testDispatcher) {
        var fetches = 0
        val repo = FakeRepository(fetchResult = {
            val first = fetches++ == 0
            flow { if (first) emit(listOf(post("a"), post("b"))) else { kotlinx.coroutines.delay(1_000); emit(listOf(post("a"))) } }
        })
        val viewModel = MainScreenViewModel(repo, testDispatcher)
        viewModel.refreshExplore()
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.refreshExplore(forceRefresh = true)
        testDispatcher.scheduler.advanceTimeBy(500)
        viewModel.hidePost(post("a"))
        testDispatcher.scheduler.advanceUntilIdle()

        val data = (viewModel.exploreState.value as MainScreenUiState.Success).data
        assert(data.map { it.id } == listOf("b")) { "got ${data.map { it.id }}" }
    }

    @Test
    fun `typed text becomes a valid subreddit name or none`() {
        val cases = mapOf("/r/Aww" to "aww", "r/aww/" to "aww", "ask reddit" to "askreddit", "funny+videos" to "funny+videos",
            "c++" to "", "pets & animals" to "", " " to "")
        for ((typed, name) in cases) assert(typedSubredditName(typed) == name) { "$typed -> ${typedSubredditName(typed)}" }
    }

    @Test
    fun `just under a year is 11 months, not 12`() {
        val now = System.currentTimeMillis() / 1000
        assert(com.lean.reddittube.utils.formatRelativeTime(now - 362 * 86400L) == "11mo ago")
        assert(com.lean.reddittube.utils.formatRelativeTime(now - 366 * 86400L) == "1y ago")
    }
}
