package com.lean.reddittube.data

import android.content.Context
import android.util.Log
import com.lean.reddittube.utils.RedditOAuthHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

// Simplified representation of Reddit posts containing video elements. Enforces OAuth.
@androidx.compose.runtime.Immutable
data class RedditPost(
    val id: String,
    val title: String,
    val subreddit: String,
    val author: String,
    val score: Int,
    val permalink: String,
    val videoUrl: String,
    val fallbackUrl: String,
    val dashUrl: String,
    val hlsUrl: String,
    val thumbnailUrl: String = "",
    val numComments: Int = 0,
    val duration: Int = 0,
    val over18: Boolean = false,
    val createdUtc: Long = 0L,
    val contentUrl: String = "",
    val isGif: Boolean = false,
    /** Still-image posts (video fields are empty); only present when the media mode is "All". */
    val imageUrl: String = ""
) {
    val isImage: Boolean get() = imageUrl.isNotEmpty() && videoUrl.isEmpty()

    val isGifMedia: Boolean
        get() = isGif ||
            contentUrl.contains("redgifs.com", ignoreCase = true) ||
            contentUrl.contains("gfycat.com", ignoreCase = true) ||
            videoUrl.contains("redgifs.com", ignoreCase = true) ||
            fallbackUrl.contains("redgifs.com", ignoreCase = true) ||
            contentUrl.endsWith(".gif", ignoreCase = true) ||
            contentUrl.endsWith(".gifv", ignoreCase = true) ||
            videoUrl.endsWith(".gif", ignoreCase = true) ||
            fallbackUrl.endsWith(".gif", ignoreCase = true)
}

@androidx.compose.runtime.Immutable
data class RedditComment(
    val id: String,
    val author: String,
    val body: String,
    val score: Int,
    val createdUtc: Long,
    val images: List<CommentImage> = emptyList()
)

/** A picture, GIF or emote in a comment, with its original size (0 when Reddit does not give one). */
@androidx.compose.runtime.Immutable
data class CommentImage(val url: String, val width: Int, val height: Int)

// Sealed error hierarchy for typed error handling
sealed class RedditError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NetworkError(msg: String, cause: Throwable? = null) : RedditError(msg, cause)
    class RateLimited(retryAfter: Long) : RedditError("Rate limited by Reddit API. Retry after ${retryAfter}s")
    class NoVideosFound(subreddits: String) : RedditError("Could not retrieve videos from r/$subreddits. Check your API Client ID and connection.")
    class TokenExpired : RedditError("Access token expired. Retrying...")
    class Unknown(msg: String, cause: Throwable? = null) : RedditError(msg, cause)
}

data class SearchVideosResult(val posts: List<RedditPost>, val after: String?)
// complete is false when part of the search failed, so the result must not be cached
data class SearchSubredditsResult(val subreddits: List<String>, val after: String?, val complete: Boolean = true)

interface DataRepository {
    fun getContext(): Context
    fun fetchRedditVideos(subreddits: String, sort: String = "hot", feed: String = "explore"): Flow<List<RedditPost>>
    fun searchSubreddits(query: String): Flow<List<String>>
    fun searchSubredditsPaged(query: String, after: String? = null): Flow<SearchSubredditsResult>
    fun searchRedditVideos(query: String, sort: String = "relevance", subreddit: String? = null): Flow<List<RedditPost>>
    fun searchRedditVideosPaged(query: String, sort: String = "relevance", after: String? = null, subreddit: String? = null): Flow<SearchVideosResult>
    fun fetchMoreVideos(subreddits: String, afterMap: Map<String, String?>, sort: String = "hot", feed: String = "explore"): Flow<FetchMoreResult>
    fun fetchPostComments(subreddit: String, postId: String): Flow<List<RedditComment>>
    fun getAfterMap(feed: String = "explore"): Map<String, String?>
    fun saveAfterMap(map: Map<String, String?>, feed: String = "explore")
}

// batch result plus per-subreddit cursors for infinite scroll
data class FetchMoreResult(val posts: List<RedditPost>, val afterMap: Map<String, String?>)

private const val MIN_REQUEST_INTERVAL_MS = 200L
// Longest a request waits for pacing: past this, send it and let a 429 say so
private const val MAX_PACE_GAP_MS = 5_000L
// Pacing starts below this many requests left in Reddit's window, and aims to leave the reserve unused
private const val LOW_QUOTA = 20.0
private const val QUOTA_RESERVE = 5.0

/** Gap to keep between requests: the minimum while quota is plentiful, else the time left spread over what is left. */
internal fun pacedGapMs(remaining: Double?, msToReset: Long): Long {
    if (remaining == null || msToReset <= 0 || remaining >= LOW_QUOTA) return MIN_REQUEST_INTERVAL_MS
    val spread = (msToReset / (remaining - QUOTA_RESERVE).coerceAtLeast(1.0)).toLong()
    return spread.coerceIn(MIN_REQUEST_INTERVAL_MS, MAX_PACE_GAP_MS)
}

class DefaultDataRepository(
    private val context: Context,
    // Tests pass canned responses
    private val openConnection: (String) -> HttpURLConnection = { URL(it).openConnection() as HttpURLConnection }
) : DataRepository {
    override fun getContext(): Context = context

    // Global request throttle to protect against rate limits while permitting rapid bursts
    private val lastRequestTime = AtomicLong(0)
    private val requestMutex = Mutex()
    // From the last response's X-Ratelimit headers; null until Reddit sends them
    @Volatile private var quotaRemaining: Double? = null
    @Volatile private var quotaResetAt = 0L

    private fun readQuota(conn: HttpURLConnection): String {
        val remaining = conn.getHeaderField("X-Ratelimit-Remaining")?.toDoubleOrNull()
        val resetS = conn.getHeaderField("X-Ratelimit-Reset")?.toLongOrNull()
        if (remaining != null && resetS != null) {
            quotaRemaining = remaining
            quotaResetAt = System.currentTimeMillis() + resetS * 1000
        }
        return "quota used=${conn.getHeaderField("X-Ratelimit-Used")} remaining=$remaining reset=${resetS}s"
    }

    private companion object {
        const val MAX_RETRIES = 2
        // A longer Retry-After is reported to the caller instead of blocking it
        const val MAX_RETRY_WAIT_S = 5L
        // Subreddit names are [A-Za-z0-9_] joined by '+': anything else would change the URL path or query
        val UNSAFE_SUBREDDIT_CHARS = Regex("[^A-Za-z0-9_+]")
    }

    private fun requireToken(): String = RedditOAuthHelper.getOrFetchAccessToken(context)
        ?: throw RedditError.Unknown("Failed to authenticate with Reddit. Check your connection.")

    private fun safeSubs(subreddits: String) = subreddits.replace(UNSAFE_SUBREDDIT_CHARS, "")

    internal class Listing(val posts: List<RedditPost>, val after: String?)

    /** One Reddit listing page: its video posts and the cursor for the next page (null at the end). */
    internal fun parseListing(json: JSONObject): Listing? {
        val data = json.optJSONObject("data") ?: return null
        val children = data.optJSONArray("children") ?: return null
        val posts = (0 until children.length()).mapNotNull { i ->
            children.optJSONObject(i)?.optJSONObject("data")?.let { parseRedditPost(it) }
        }
        val after = if (data.isNull("after")) null else data.optString("after").ifEmpty { null }
        return Listing(posts, after)
    }

    private fun MutableList<RedditPost>.addNew(posts: List<RedditPost>) {
        posts.forEach { post -> if (none { it.id == post.id }) add(post) }
    }

    // "top?t=week" -> ("top", "&t=week")
    private fun splitSort(sort: String) = sort.substringBefore("?") to
        if (sort.contains("?")) "&" + sort.substringAfter("?") else ""

    /**
     * Throttled HTTP request with 429 retry. Returns raw response body string or null.
     */
    private suspend fun performRawRequest(urlStr: String, token: String, timeout: Int = 15000): String? {
        for (attempt in 0 until MAX_RETRIES) {
            requestMutex.withLock {
                val now = System.currentTimeMillis()
                val gap = pacedGapMs(quotaRemaining, quotaResetAt - now)
                val elapsed = now - lastRequestTime.get()
                if (elapsed < gap) {
                    delay(gap - elapsed)
                }
                lastRequestTime.set(System.currentTimeMillis())
            }

            val conn = openConnection(urlStr)
            try {
                conn.requestMethod = "GET"
                conn.setRequestProperty("Authorization", "Bearer $token")
                conn.setRequestProperty("User-Agent", RedditOAuthHelper.getUserAgent(context))
                conn.setRequestProperty("Connection", "keep-alive")
                conn.connectTimeout = timeout
                conn.readTimeout = timeout

                val code = conn.responseCode
                Log.i("RedditRepository", "request $urlStr → $code (attempt ${attempt + 1}), ${readQuota(conn)}")

                if (code == 200) {
                    val stream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                        java.util.zip.GZIPInputStream(conn.inputStream)
                    } else {
                        conn.inputStream
                    }
                    return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                }

                if (code == 429) {
                    val retryAfter = conn.getHeaderField("Retry-After")?.toLongOrNull() ?: 60L
                    Log.w("RedditRepository", "429 rate limited, Retry-After=${retryAfter}s")
                    if (attempt < MAX_RETRIES - 1 && retryAfter <= MAX_RETRY_WAIT_S) {
                        delay(retryAfter * 1000)
                        continue
                    }
                    throw RedditError.RateLimited(retryAfter)
                }

                // non-200 non-429 → don't retry, caller handles
                Log.w("RedditRepository", "HTTP $code for $urlStr")
                return null
            } catch (e: RedditError.RateLimited) {
                throw e
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("RedditRepository", "request error: ${e.message}")
                return null
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    /**
     * Throttled HTTP request with 429 retry. Returns parsed JSONObject or null.
     * single choke point for all Reddit API calls
     */
    private suspend fun performRequest(urlStr: String, token: String, timeout: Int = 15000): JSONObject? {
        val raw = performRawRequest(urlStr, token, timeout) ?: return null
        return try {
            JSONObject(raw)
        } catch (_: Exception) {
            null
        }
    }

    override fun fetchPostComments(subreddit: String, postId: String): Flow<List<RedditComment>> = flow {
        val token = RedditOAuthHelper.getOrFetchAccessToken(context)
        // A failure is not "no comments": the caller must be able to tell them apart
        val failed = "Could not load the comments. Check your connection."
        if (token == null) throw RedditError.NetworkError(failed)
        val comments = mutableListOf<RedditComment>()
        try {
            val url = "https://oauth.reddit.com/r/$subreddit/comments/$postId.json?limit=100&sort=top&raw_json=1"
            val raw = performRawRequest(url, token, timeout = 10000) ?: throw RedditError.NetworkError(failed)
            run {
                val jsonArray = org.json.JSONArray(raw)
                if (jsonArray.length() > 1) {
                    val commentListing = jsonArray.getJSONObject(1)
                    val dataObj = commentListing.optJSONObject("data")
                    val children = dataObj?.optJSONArray("children")
                    if (children != null) {
                        for (i in 0 until children.length()) {
                            val child = children.getJSONObject(i)
                            val kind = child.optString("kind", "")
                            if (kind == "t1") {
                                val cData = child.optJSONObject("data") ?: continue
                                parseComment(cData)?.let { comments.add(it) }
                            }
                        }
                    }
                }
            }
            comments.sortByDescending { it.score }
        } catch (e: RedditError) {
            throw e
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("RedditRepository", "fetchPostComments error: ${e.message}")
            throw RedditError.NetworkError(failed, e)
        }
        emit(comments)
    }.flowOn(Dispatchers.IO)

    override fun searchSubreddits(query: String): Flow<List<String>> = flow {
        searchSubredditsPaged(query, null).collect { emit(it.subreddits) }
    }

    override fun searchSubredditsPaged(query: String, after: String?): Flow<SearchSubredditsResult> = flow {
        val token = requireToken()
        var error: RedditError? = null
        val results = mutableListOf<String>()
        val seenNames = mutableSetOf<String>()
        var nextAfter: String? = null
        try {
            val encoded = java.net.URLEncoder.encode(query, "UTF-8")
            // On initial search page, query autocomplete first for direct subreddit name matches
            if (after == null) {
                try {
                    val autoUrl = "https://oauth.reddit.com/api/subreddit_autocomplete_v2.json?query=$encoded&limit=25&include_over_18=on&include_profiles=false"
                    val autoJson = performRequest(autoUrl, token, timeout = 6000)
                    val autoChildren = autoJson?.optJSONObject("data")?.optJSONArray("children")
                    if (autoChildren != null) {
                        for (i in 0 until autoChildren.length()) {
                            val child = autoChildren.getJSONObject(i)
                            if (child.optString("kind") == "t5") {
                                val name = child.optJSONObject("data")?.optString("display_name", "")?.ifEmpty { null }
                                if (name != null && seenNames.add(name.lowercase())) {
                                    results.add(name)
                                }
                            }
                        }
                    }
                } catch (e: RedditError.RateLimited) {
                    throw e
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("RedditRepository", "autocomplete error: ${e.message}")
                }
            }

            // Also query subreddits/search.json for directory and topic matches and pagination
            val searchUrl = "https://oauth.reddit.com/subreddits/search.json?q=$encoded&limit=25&include_over_18=on" +
                (if (after != null) "&after=$after" else "")
            val json = performRequest(searchUrl, token, timeout = 8000)
            if (json == null) error = RedditError.NetworkError("Search failed. Check your connection.")
            val data = json?.optJSONObject("data")
            nextAfter = if (data != null && data.has("after") && !data.isNull("after")) data.optString("after").ifEmpty { null } else null
            val children = data?.optJSONArray("children")
            if (children != null) {
                for (i in 0 until children.length()) {
                    val name = children.getJSONObject(i).optJSONObject("data")?.optString("display_name", "")?.ifEmpty { null }
                    if (name != null && seenNames.add(name.lowercase())) {
                        results.add(name)
                    }
                }
            }
        } catch (e: RedditError.RateLimited) {
            Log.w("RedditRepository", "search rate limited: ${e.message}")
            error = e
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("RedditRepository", "search error: ${e.message}")
            error = RedditError.NetworkError("Search failed. Check your connection.", e)
        }
        // A failure is not "no results": the caller must be able to tell them apart
        if (results.isEmpty()) error?.let { throw it }
        emit(SearchSubredditsResult(results, nextAfter, complete = error == null))
    }.flowOn(Dispatchers.IO)

    override fun searchRedditVideos(query: String, sort: String, subreddit: String?): Flow<List<RedditPost>> = flow {
        searchRedditVideosPaged(query, sort, null, subreddit).collect { emit(it.posts) }
    }

    override fun searchRedditVideosPaged(query: String, sort: String, after: String?, subreddit: String?): Flow<SearchVideosResult> = flow {
        val token = requireToken()
        var error: RedditError? = null
        val results = mutableListOf<RedditPost>()
        var currentAfter = after
        var finalAfter: String? = null
        try {
            for (page in 0 until 2) {
                val sortParam = sort.substringBefore('&').substringBefore('?')
                val timeParam = if (sort.contains("t=")) "&t=" + sort.substringAfter("t=").substringBefore('&') else ""
                val cleanSub = subreddit?.trim()?.removePrefix("r/")?.let { safeSubs(it) }?.takeIf { it.isNotEmpty() }
                val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")
                val scope = if (cleanSub != null) "r/$cleanSub/search.json?q=$encodedQuery&restrict_sr=1" else "search.json?q=$encodedQuery"
                val url = "https://oauth.reddit.com/$scope&type=link&sort=$sortParam$timeParam&limit=100&raw_json=1&include_over_18=on" +
                    (if (currentAfter != null) "&after=$currentAfter" else "")
                val listing = performRequest(url, token, timeout = 10000)?.let { parseListing(it) }
                if (listing == null) {
                    error = RedditError.NetworkError("Search failed. Check your connection.")
                    break
                }
                currentAfter = listing.after
                // The last page's cursor, so a finished search reports null instead of repeating its final page
                finalAfter = listing.after
                results.addNew(listing.posts)
                if (results.size >= 20 || currentAfter == null) break
            }
        } catch (e: RedditError.RateLimited) {
            Log.w("RedditRepository", "video search rate limited: ${e.message}")
            error = e
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("RedditRepository", "video search error: ${e.message}")
            error = RedditError.NetworkError("Search failed. Check your connection.", e)
        }
        // A failure is not "no results": the caller must be able to tell them apart
        if (results.isEmpty()) error?.let { throw it }
        emit(SearchVideosResult(results, finalAfter))
    }.flowOn(Dispatchers.IO)

    override fun fetchRedditVideos(subreddits: String, sort: String, feed: String): Flow<List<RedditPost>> = flow {
        Log.i("RedditRepository", "Connecting to Reddit API using RedReader Client ID, sort=$sort, feed=$feed")
        val list = fetchOAuthJsonVideos(subreddits, sort, feed)
        
        if (list.isEmpty()) {
            throw RedditError.NoVideosFound(subreddits)
        }
        
        emit(list)
    }.flowOn(Dispatchers.IO)

    override fun fetchMoreVideos(subreddits: String, afterMap: Map<String, String?>, sort: String, feed: String): Flow<FetchMoreResult> = flow {
        val token = RedditOAuthHelper.getOrFetchAccessToken(context) ?: run { emit(FetchMoreResult(emptyList(), afterMap)); return@flow }
        val cleanSubs = safeSubs(subreddits)
        val perSub = cleanSubs.split("+").filter { it.isNotEmpty() }
        if (perSub.isEmpty()) { emit(FetchMoreResult(emptyList(), afterMap)); return@flow }
        // A multi-subreddit feed is one combined listing with a single cursor under its full name,
        // unless its first load fell back to per-subreddit cursors
        val subs = if (perSub.none { it != cleanSubs && afterMap.containsKey(it) }) listOf(cleanSubs) else perSub

        val pages = coroutineScope {
            subs.map { sub -> async(Dispatchers.IO) { fetchMoreFor(sub, afterMap, token, sort) } }.awaitAll()
        }
        // Only this query's cursors: a null cursor means that subreddit is finished, a missing one that it has not been loaded yet
        val nextAfterMap = HashMap<String, String?>()
        subs.zip(pages).forEach { (sub, page) ->
            if (page.ended) nextAfterMap[sub] = null else page.after?.let { nextAfterMap[sub] = it }
        }
        emit(FetchMoreResult(pages.flatMap { it.posts }.distinctBy { it.id }, nextAfterMap))
    }.flowOn(Dispatchers.IO)

    private class SubPage(val posts: List<RedditPost>, val after: String?, val ended: Boolean)

    private suspend fun fetchMoreFor(sub: String, afterMap: Map<String, String?>, token: String, sort: String): SubPage {
        if (afterMap.containsKey(sub) && afterMap[sub] == null) return SubPage(emptyList(), null, ended = true)
        var after = afterMap[sub]
        var ended = false
        val posts = mutableListOf<RedditPost>()
        val (sortPath, sortExtra) = splitSort(sort)
        for (page in 0 until 5) {
            if (posts.size >= 15) break
            try {
                val urlStr = "https://oauth.reddit.com/r/$sub/$sortPath.json?limit=25&raw_json=1&include_over_18=on$sortExtra" +
                    (if (after != null) "&after=$after" else "")
                val listing = parseListing(performRequest(urlStr, token) ?: break) ?: break
                posts.addNew(listing.posts)
                after = listing.after
                if (after == null) { ended = true; break }
            } catch (e: RedditError.RateLimited) {
                Log.w("RedditRepository", "fetchMore r/$sub rate limited, stopping")
                break
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("RedditRepository", "fetchMore r/$sub page $page error: ${e.message}")
                break
            }
        }
        return SubPage(posts, after, ended)
    }

    // Combined multi-subreddit fetch in a single fast HTTP query with fallback
    private suspend fun fetchOAuthJsonVideos(subreddits: String, sort: String = "hot", feed: String = "explore"): List<RedditPost> = coroutineScope {
        val cleanSubs = safeSubs(subreddits)
        if (cleanSubs.isEmpty()) return@coroutineScope emptyList()
        // A fresh load restarts every cursor of this feed, so cursors of a previous query cannot linger
        synchronized(afterMaps) { feedMap(feed).clear() }

        val token = requireToken()

        // 1. Fast path: combined multi-subreddit query in a single HTTP request (~300ms)
        val combinedResult = performOAuthRequest(cleanSubs, token, sort, feed)
        if (combinedResult.isNotEmpty()) {
            Log.i("RedditRepository", "fetchOAuthJsonVideos returning ${combinedResult.size} combined videos for $subreddits")
            return@coroutineScope combinedResult
        }

        // 2. Fallback: per-subreddit parallel queries if combined query returned empty
        val subs = cleanSubs.split("+").filter { it.isNotEmpty() }
        if (subs.size <= 1) return@coroutineScope combinedResult

        val rateLimited = java.util.concurrent.atomic.AtomicReference<RedditError.RateLimited?>()
        val deferredLists = subs.take(6).map { sub ->
            async(Dispatchers.IO) {
                try {
                    var result = performOAuthRequest(sub, token, sort, feed)
                    if (result.isEmpty()) {
                        val freshToken = RedditOAuthHelper.getOrFetchAccessToken(context)
                        // Retry only with a different token: the cached one just returned nothing
                        if (freshToken != null && freshToken != token) {
                            result = performOAuthRequest(sub, freshToken, sort, feed)
                        }
                    }
                    result
                } catch (e: RedditError.RateLimited) {
                    // Keep what the other subreddits returned
                    rateLimited.set(e)
                    emptyList()
                }
            }
        }
        val allLists = deferredLists.awaitAll()

        val mergedList = mutableListOf<RedditPost>()
        val seenIds = mutableSetOf<String>()
        var index = 0
        var addedAny = true
        while (addedAny) {
            addedAny = false
            for (list in allLists) {
                if (index < list.size) {
                    val post = list[index]
                    if (seenIds.add(post.id)) {
                        mergedList.add(post)
                    }
                    addedAny = true
                }
            }
            index++
        }
        if (mergedList.isEmpty()) rateLimited.get()?.let { throw it }
        Log.i("RedditRepository", "fetchOAuthJsonVideos returning ${mergedList.size} merged videos for $subreddits")
        mergedList
    }

    // per-feed after cursors (explore + subscribed kept separate so a sub in both feeds doesn't clobber)
    private val afterMaps = mutableMapOf<String, MutableMap<String, String?>>().apply {
        put("explore", mutableMapOf())
        put("subscribed", mutableMapOf())
    }

    // Written from parallel per-subreddit IO coroutines: every access goes through this lock
    // (plain maps, since cursors can be null and ConcurrentHashMap rejects null values).
    private fun feedMap(feed: String): MutableMap<String, String?> = afterMaps.getOrPut(feed) { mutableMapOf() }

    private fun setAfter(feed: String, subreddit: String, after: String?) = synchronized(afterMaps) {
        feedMap(feed)[subreddit] = after
    }

    override fun getAfterMap(feed: String): Map<String, String?> = synchronized(afterMaps) { feedMap(feed).toMap() }

    override fun saveAfterMap(map: Map<String, String?>, feed: String) = synchronized(afterMaps) {
        // The map always describes the whole current query, so replace instead of merge
        feedMap(feed).apply { clear(); putAll(map) }
        Unit
    }

    private fun previewMp4Url(targetData: JSONObject, childData: JSONObject): String =
        (targetData.optJSONObject("preview") ?: childData.optJSONObject("preview"))
            ?.optJSONArray("images")
            ?.optJSONObject(0)
            ?.optJSONObject("variants")
            ?.optJSONObject("mp4")
            ?.optJSONObject("source")
            ?.optString("url", "")
            ?.replace("&amp;", "&") ?: ""

    internal fun parseRedditPost(childData: JSONObject): RedditPost? {
        val targetData = childData.optJSONArray("crosspost_parent_list")?.optJSONObject(0) ?: childData

        val isVideo = childData.optBoolean("is_video", false) || targetData.optBoolean("is_video", false)
        val domain = childData.optString("domain", "")
        val url = childData.optString("url", "")
        val postHint = childData.optString("post_hint", "")


        val isVideoCandidate = isVideo ||
            postHint == "hosted:video" || postHint == "rich:video" ||
            domain.contains("v.redd.it") || domain.contains("gfycat") || domain.contains("imgur") || domain.contains("redgifs") ||
            url.endsWith(".mp4") || childData.has("media") || childData.has("secure_media") || childData.has("preview") ||
            targetData.has("media") || targetData.has("secure_media") || targetData.has("preview")

        if (!isVideoCandidate) return null

        var redditVideo = targetData.optJSONObject("secure_media")?.optJSONObject("reddit_video")
        if (redditVideo == null) redditVideo = targetData.optJSONObject("media")?.optJSONObject("reddit_video")
        if (redditVideo == null) redditVideo = targetData.optJSONObject("preview")?.optJSONObject("reddit_video_preview")
        if (redditVideo == null) redditVideo = childData.optJSONObject("secure_media")?.optJSONObject("reddit_video")
        if (redditVideo == null) redditVideo = childData.optJSONObject("media")?.optJSONObject("reddit_video")
        if (redditVideo == null) redditVideo = childData.optJSONObject("preview")?.optJSONObject("reddit_video_preview")

        val rawUrl = targetData.optString("url_overridden_by_dest", targetData.optString("url", "")).ifEmpty {
            childData.optString("url_overridden_by_dest", childData.optString("url", ""))
        }.let {
            if (it.contains("reddit.com/r/") && childData.optString("url_overridden_by_dest").isNotEmpty()) {
                childData.optString("url_overridden_by_dest")
            } else it
        }

        var fallbackUrl = ""
        var dashUrl = ""
        var hlsUrl = ""
        var duration = 0

        val imgurDirect = com.lean.reddittube.utils.ExternalMediaResolver.resolveImgurDirectUrl(rawUrl)
        val isRedgifs = com.lean.reddittube.utils.ExternalMediaResolver.isRedgifsUrl(rawUrl) ||
            targetData.optString("domain", "").contains("redgifs", ignoreCase = true) ||
            childData.optString("domain", "").contains("redgifs", ignoreCase = true) ||
            targetData.optJSONObject("media")?.optString("type", "")?.contains("redgifs", ignoreCase = true) == true ||
            childData.optJSONObject("media")?.optString("type", "")?.contains("redgifs", ignoreCase = true) == true

        if (imgurDirect != null) {
            fallbackUrl = imgurDirect
            dashUrl = ""
            hlsUrl = ""
        } else if (isRedgifs) {
            val directRedgifs = com.lean.reddittube.utils.ExternalMediaResolver.resolveDirectRedgifsUrlFromPost(targetData, childData)
                ?: com.lean.reddittube.utils.ExternalMediaResolver.getCachedRedgifsVideo(rawUrl)
            if (directRedgifs != null) {
                fallbackUrl = directRedgifs
                dashUrl = ""
                hlsUrl = ""
            } else {
                val previewFallback = targetData.optJSONObject("preview")?.optJSONObject("reddit_video_preview")?.optString("fallback_url")?.replace("&amp;", "&")
                    ?: childData.optJSONObject("preview")?.optJSONObject("reddit_video_preview")?.optString("fallback_url")?.replace("&amp;", "&")
                val mp4Variant = previewMp4Url(targetData, childData)
                fallbackUrl = if (!previewFallback.isNullOrEmpty()) previewFallback else if (mp4Variant.isNotEmpty()) mp4Variant else rawUrl
                dashUrl = ""
                hlsUrl = ""
            }
        } else if (redditVideo != null) {
            fallbackUrl = redditVideo.optString("fallback_url").replace("&amp;", "&")
            dashUrl = redditVideo.optString("dash_url").replace("&amp;", "&")
            hlsUrl = redditVideo.optString("hls_url").replace("&amp;", "&")
            duration = redditVideo.optInt("duration", 0)
        } else {
            val mp4Variant = previewMp4Url(targetData, childData)

            if (mp4Variant.isNotEmpty()) {
                fallbackUrl = mp4Variant
            } else {
                val directUrl = rawUrl
                if (directUrl.endsWith(".mp4", ignoreCase = true)) {
                    fallbackUrl = directUrl
                }
            }
        }

        val videoUrl = if (fallbackUrl.isNotEmpty()) fallbackUrl else if (hlsUrl.isNotEmpty()) hlsUrl else dashUrl
        val mode = MediaMode.get(context)
        var imageUrl = ""
        if (videoUrl.isEmpty()) {
            if (mode != MediaMode.ALL) return null
            imageUrl = stillImageUrl(childData, targetData, rawUrl)
            if (imageUrl.isEmpty()) return null
        }

        val previewObj = targetData.optJSONObject("preview") ?: childData.optJSONObject("preview")
        val previewSource = previewObj
            ?.optJSONArray("images")
            ?.optJSONObject(0)
            ?.optJSONObject("source")
            ?.optString("url", "")
            ?.replace("&amp;", "&") ?: ""

        val rawChildThumb = childData.optString("thumbnail", "")
        val rawTargetThumb = targetData.optString("thumbnail", "")
        val fallbackThumb = if (rawChildThumb.startsWith("http")) rawChildThumb else rawTargetThumb

        val thumb = when {
            // A still image's full-size preview can exceed the thumbnail size cap
            imageUrl.isNotEmpty() -> pickPreviewUrl(previewObj, 640) ?: fallbackThumb.takeIf { it.startsWith("http") } ?: ""
            previewSource.startsWith("http") -> previewSource
            fallbackThumb.startsWith("http") && fallbackThumb != "nsfw" && fallbackThumb != "default" && fallbackThumb != "spoiler" -> fallbackThumb
            else -> ""
        }

        val isOver18 = childData.optBoolean("over_18", false) || targetData.optBoolean("over_18", false)
        val nsfwAllowed = context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, Context.MODE_PRIVATE).getBoolean("pref_unrestricted_nsfw", true)
        if (isOver18 && !nsfwAllowed) return null

        val createdUtc = (childData.optDouble("created_utc", 0.0)).toLong().let {
            if (it > 0L) it else (targetData.optDouble("created_utc", 0.0)).toLong()
        }

        val isRedditGif = redditVideo?.optBoolean("is_gif", false) == true
        val hasGifVariant = (targetData.optJSONObject("preview") ?: childData.optJSONObject("preview"))
            ?.optJSONArray("images")
            ?.optJSONObject(0)
            ?.optJSONObject("variants")
            ?.has("gif") == true
        val isGifUrl = rawUrl.contains(".gif", ignoreCase = true) ||
            childData.optString("url", "").contains(".gif", ignoreCase = true) ||
            targetData.optString("url", "").contains(".gif", ignoreCase = true)
        val isGifDetected = isRedgifs || isRedditGif || hasGifVariant || isGifUrl
        if (mode == MediaMode.VIDEOS && isGifDetected && videoUrl.isNotEmpty()) return null

        return RedditPost(
            id = childData.optString("id"),
            title = childData.optString("title"),
            subreddit = childData.optString("subreddit"),
            author = "",
            score = childData.optInt("score"),
            permalink = childData.optString("permalink"),
            videoUrl = videoUrl,
            fallbackUrl = fallbackUrl,
            dashUrl = dashUrl,
            hlsUrl = hlsUrl,
            thumbnailUrl = thumb,
            numComments = childData.optInt("num_comments"),
            duration = duration,
            over18 = isOver18,
            createdUtc = createdUtc,
            contentUrl = rawUrl,
            isGif = isGifDetected,
            imageUrl = imageUrl
        )
    }

    /** A still image the player can show, or "" (galleries, animated GIFs without a video variant, non-images). */
    private fun stillImageUrl(childData: JSONObject, targetData: JSONObject, rawUrl: String): String {
        if (childData.optBoolean("is_gallery", false) || targetData.optBoolean("is_gallery", false)) return ""
        val isStill = targetData.optString("post_hint", childData.optString("post_hint", "")) == "image" ||
            Regex("\\.(jpe?g|png|webp)(\\?.*)?$", RegexOption.IGNORE_CASE).containsMatchIn(rawUrl)
        if (!isStill || rawUrl.contains(".gif", ignoreCase = true)) return ""
        val preview = targetData.optJSONObject("preview") ?: childData.optJSONObject("preview")
        // The preview is a scaled copy that fits the bitmap size cap; a raw original can be many MB
        return pickPreviewUrl(preview, 1080) ?: rawUrl.takeIf { it.startsWith("https://") } ?: ""
    }

    private suspend fun performOAuthRequest(subreddit: String, token: String, sort: String = "hot", feed: String = "explore"): List<RedditPost> {
        val list = mutableListOf<RedditPost>()
        var after: String? = null
        var ended = false
        var rateLimited = false
        val (sortPath, sortExtra) = splitSort(sort)
        for (page in 0 until 5) {
            if (list.size >= 25) break
            try {
                val urlStr = "https://oauth.reddit.com/r/$subreddit/$sortPath.json?limit=50&raw_json=1&include_over_18=on$sortExtra" +
                    (if (after != null) "&after=$after" else "")
                // throttled request
                val listing = parseListing(performRequest(urlStr, token) ?: break) ?: break
                after = listing.after
                list.addNew(listing.posts)
                if (after == null) { ended = true; break }
            } catch (e: RedditError.RateLimited) {
                Log.w("RedditRepository", "r/$subreddit rate limited on page $page")
                if (list.isEmpty()) throw e
                rateLimited = true
                break
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("RedditRepository", "r/$subreddit page $page error: ${e.message}")
                break
            }
        }

        // Fallback: If anonymous OAuth returned 0 videos, try public JSON endpoint
        if (list.isEmpty()) {
            try {
                val publicUrl = "https://www.reddit.com/r/$subreddit/$sortPath.json?limit=50&raw_json=1&include_over_18=on$sortExtra"
                performRawPublicRequest(publicUrl)?.let { parseListing(JSONObject(it)) }?.let {
                    list.addNew(it.posts)
                    // Stands in for the first page only when that page did not load
                    if (after == null && !ended) {
                        after = it.after
                        ended = after == null
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("RedditRepository", "r/$subreddit public fallback error: ${e.message}")
            }
        }

        // server-side video filtering for text-heavy subreddits
        if (list.size < 8 && !rateLimited) {
            try {
                val searchUrl = "https://oauth.reddit.com/r/$subreddit/search.json?q=site:v.redd.it&restrict_sr=1&sort=$sortPath&limit=50&raw_json=1&include_over_18=on$sortExtra"
                performRequest(searchUrl, token)?.let { parseListing(it) }?.let { list.addNew(it.posts) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: RedditError.RateLimited) {
                if (list.isEmpty()) throw e
            } catch (e: Exception) {
                Log.w("RedditRepository", "r/$subreddit site:v.redd.it search fallback failed: ${e.message}")
            }
        }

        // A null cursor means "end of feed": leave it unset when the page failed to load
        if (after != null || ended) setAfter(feed, subreddit, after)
        Log.i("RedditRepository", "r/$subreddit parsed ${list.size} videos, after=$after")
        return list
    }

    private suspend fun performRawPublicRequest(urlStr: String, timeout: Int = 12000): String? = withContext(Dispatchers.IO) {
        val conn = openConnection(urlStr)
        try {
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", RedditOAuthHelper.getUserAgent(context))
            conn.setRequestProperty("Accept", "application/json")
            conn.connectTimeout = timeout
            conn.readTimeout = timeout

            if (conn.responseCode == 200) {
                val stream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                    java.util.zip.GZIPInputStream(conn.inputStream)
                } else {
                    conn.inputStream
                }
                return@withContext stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
        } catch (e: Exception) {
            Log.w("RedditRepository", "performRawPublicRequest failed for $urlStr: ${e.message}")
        } finally {
            conn.disconnect()
        }
        null
    }
}

/** Null for an empty, deleted or removed comment. Media links in the text become [RedditComment.images]. */
internal fun parseComment(data: JSONObject): RedditComment? {
    var body = data.optString("body", "").trim()
    if (body.isEmpty() || body == "[deleted]" || body == "[removed]") return null
    val media = data.optJSONObject("media_metadata")
    val images = mutableListOf<CommentImage>()
    for (id in media?.keys()?.asSequence()?.toList().orEmpty().sortedBy { data.optString("body").indexOf(it) }) {
        val image = commentImage(id, media?.optJSONObject(id) ?: continue) ?: continue
        images.add(image)
        val key = Regex.escape(id)
        body = body
            .replace(Regex("!\\[[^\\]]*\\]\\($key[^)]*\\)"), "") // ![gif](giphy|id)
            .replace(Regex("\\[([^\\]]*)\\]\\(https?://[^)\\s]*$key[^)]*\\)"), "$1") // [caption](link)
            .replace(Regex("https?://(?:preview|i)\\.redd\\.it/\\S*$key\\S*"), "")
    }
    // Reddit sends no still picture for a video uploaded to a comment: name it instead of its long link
    body = body.replace(captionedVideo, "$1 [Video]").replace(videoLink, "[Video]")
    return RedditComment(
        id = data.optString("id"),
        author = data.optString("author", "[deleted]"),
        body = body.trim(),
        score = data.optInt("score", 0),
        createdUtc = data.optLong("created_utc", 0L),
        images = images
    )
}

private val videoLink = Regex("https?://(?:www\\.)?reddit\\.com/link/\\w+/video/\\w+/player\\b")
private val captionedVideo = Regex("\\[([^\\]]*)\\]\\($videoLink\\)")
private val giphyId = Regex("giphy\\|([A-Za-z0-9]+).*")

/** The widest copy up to 640 px, else the original (a GIF shows its first frame). */
private fun commentImage(id: String, media: JSONObject): CommentImage? {
    if (media.optString("status") != "valid") {
        // Reddit's API marks GIPHY GIFs "invalid" and sends no address: ask GIPHY for the still frame
        val giphy = giphyId.matchEntire(id)?.groupValues?.get(1) ?: return null
        return CommentImage("https://i.giphy.com/media/$giphy/200_s.gif", 0, 0)
    }
    val source = media.optJSONObject("s") ?: return null
    val previews = media.optJSONArray("p")
    val preview = (0 until (previews?.length() ?: 0)).mapNotNull { previews?.optJSONObject(it) }
        .plus(source).filter { it.optInt("x") <= 640 }.maxByOrNull { it.optInt("x") }
    val url = listOf(preview?.optString("u"), source.optString("u"), source.optString("gif"))
        .firstOrNull { it?.startsWith("https://") == true } ?: return null
    return CommentImage(url.replace("&amp;", "&"), source.optInt("x"), source.optInt("y"))
}

/** The widest preview rendition not wider than [maxWidth] (else the smallest one, else the source), or null. */
internal fun pickPreviewUrl(preview: JSONObject?, maxWidth: Int): String? {
    val image = preview?.optJSONArray("images")?.optJSONObject(0) ?: return null
    val res = image.optJSONArray("resolutions")
    val renditions = (0 until (res?.length() ?: 0)).mapNotNull { res?.optJSONObject(it) }
        .filter { it.optString("url").startsWith("http") }
    val fit = renditions.filter { it.optInt("width") <= maxWidth }.maxByOrNull { it.optInt("width") }
    val source = image.optJSONObject("source")
    val sourceFits = source != null && source.optInt("width", Int.MAX_VALUE) <= maxWidth
    val chosen = when {
        sourceFits && source?.optString("url").orEmpty().startsWith("http") && (fit == null || source!!.optInt("width") >= fit.optInt("width")) -> source
        fit != null -> fit
        else -> renditions.minByOrNull { it.optInt("width") } ?: source
    }
    return chosen?.optString("url")?.replace("&amp;", "&")?.takeIf { it.startsWith("http") }
}
