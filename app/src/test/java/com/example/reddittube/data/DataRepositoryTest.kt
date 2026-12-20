package com.lean.reddittube.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito

class DataRepositoryTest {

    @Test
    fun `redditPost data class handles all fields`() {
        val post = RedditPost(
            id = "abc123",
            title = "Test Video Title",
            subreddit = "test",
            author = "testuser",
            score = 1500,
            permalink = "/r/test/comments/abc123",
            videoUrl = "https://v.redd.it/abc123/DASH_720.mp4",
            fallbackUrl = "https://v.redd.it/abc123/DASH_720.mp4",
            dashUrl = "https://v.redd.it/abc123/dash.mpd",
            hlsUrl = "https://v.redd.it/abc123/hls.m3u8",
            thumbnailUrl = "https://preview.redd.it/abc123_preview.jpg"
        )

        assert(post.id == "abc123")
        assert(post.title == "Test Video Title")
        assert(post.subreddit == "test")
        assert(post.author == "testuser")
        assert(post.score == 1500)
        assert(post.permalink == "/r/test/comments/abc123")
        assert(post.videoUrl == "https://v.redd.it/abc123/DASH_720.mp4")
        assert(post.fallbackUrl == "https://v.redd.it/abc123/DASH_720.mp4")
        assert(post.dashUrl == "https://v.redd.it/abc123/dash.mpd")
        assert(post.hlsUrl == "https://v.redd.it/abc123/hls.m3u8")
        assert(post.thumbnailUrl == "https://preview.redd.it/abc123_preview.jpg")
    }

    @Test
    fun `redditError hierarchy covers all types`() {
        val networkError = RedditError.NetworkError("Timeout", null)
        assert(networkError.message == "Timeout")

        val rateLimited = RedditError.RateLimited(60)
        assert(rateLimited.message?.contains("60") == true)

        val noVideos = RedditError.NoVideosFound("test+test2")
        assert(noVideos.message?.contains("test+test2") == true)

        val unknown = RedditError.Unknown("Something broke")
        assert(unknown.message == "Something broke")
    }

    @Test
    fun `fetchMoreResult holds posts and afterMap`() {
        val posts = listOf(
            RedditPost("1", "A", "test", "u", 1, "/r/1", "u", "u", "", "")
        )
        val afterMap = mapOf("test" to "t3_abc")
        val result = FetchMoreResult(posts, afterMap)

        assert(result.posts.size == 1)
        assert(result.afterMap["test"] == "t3_abc")
    }

    private fun repo(nsfwAllowed: Boolean = true): DefaultDataRepository {
        val prefs = Mockito.mock(SharedPreferences::class.java)
        Mockito.`when`(prefs.getBoolean(Mockito.eq("pref_unrestricted_nsfw"), Mockito.anyBoolean())).thenReturn(nsfwAllowed)
        val ctx = Mockito.mock(Context::class.java)
        Mockito.`when`(ctx.getSharedPreferences(Mockito.any(), Mockito.anyInt())).thenReturn(prefs)
        return DefaultDataRepository(ctx)
    }

    private val redditVideoJson = """{"id":"a1","title":"t","subreddit":"videos","is_video":true,
        "secure_media":{"reddit_video":{"fallback_url":"https://v.redd.it/x/DASH_720.mp4?source=fallback&amp;a=1",
        "dash_url":"https://v.redd.it/x/DASHPlaylist.mpd","hls_url":"https://v.redd.it/x/HLS.m3u8","duration":12}}}"""

    @Test
    fun `parse reddit hosted video decodes urls and duration`() {
        val post = repo().parseRedditPost(JSONObject(redditVideoJson))
        assertNotNull(post)
        assertEquals("https://v.redd.it/x/DASH_720.mp4?source=fallback&a=1", post!!.fallbackUrl)
        assertEquals("https://v.redd.it/x/DASHPlaylist.mpd", post.dashUrl)
        assertEquals(12, post.duration)
    }

    @Test
    fun `parse crosspost takes the video of the parent post`() {
        val json = """{"id":"x1","title":"t","subreddit":"b","crosspost_parent_list":[$redditVideoJson]}"""
        assertEquals("https://v.redd.it/x/DASH_720.mp4?source=fallback&a=1", repo().parseRedditPost(JSONObject(json))?.fallbackUrl)
    }

    @Test
    fun `parse text post is not a video`() {
        val json = """{"id":"c","title":"t","subreddit":"x","selftext":"hi","url":"https://reddit.com/r/x/c"}"""
        assertNull(repo().parseRedditPost(JSONObject(json)))
    }

    @Test
    fun `parse imgur still image is dropped but imgur gifv becomes mp4`() {
        fun imgur(url: String) = """{"id":"b","title":"t","subreddit":"pics","domain":"i.imgur.com","url":"$url",
            "preview":{"images":[{"source":{"url":"https://preview.redd.it/x.jpg"}}]}}"""
        assertNull(repo().parseRedditPost(JSONObject(imgur("https://i.imgur.com/abc1234.jpg"))))
        assertEquals("https://i.imgur.com/abc1234.mp4", repo().parseRedditPost(JSONObject(imgur("https://i.imgur.com/abc1234.gifv")))?.videoUrl)
    }

    @Test
    fun `parse nsfw video follows the unrestricted setting`() {
        val json = redditVideoJson.replace("\"is_video\":true,", "\"is_video\":true,\"over_18\":true,")
        assertNull(repo(nsfwAllowed = false).parseRedditPost(JSONObject(json)))
        assertEquals(true, repo(nsfwAllowed = true).parseRedditPost(JSONObject(json))?.over18)
    }

    @Test
    fun `listing keeps only video posts and reports the next cursor`() {
        val json = """{"data":{"after":"t3_next","children":[{"data":$redditVideoJson},
            {"data":{"id":"c","title":"t","subreddit":"x","selftext":"hi"}}]}}"""
        val listing = repo().parseListing(JSONObject(json))!!
        assertEquals(listOf("a1"), listing.posts.map { it.id })
        assertEquals("t3_next", listing.after)
    }

    @Test
    fun `listing at the end of a feed has no cursor`() {
        // JSON null, empty string and a missing key all mean "no more pages"
        listOf("\"after\":null,", "\"after\":\"\",", "").forEach { after ->
            val listing = repo().parseListing(JSONObject("""{"data":{$after"children":[]}}"""))!!
            assertNull(listing.after)
        }
        assertNull(repo().parseListing(JSONObject("""{"error":404}""")))
    }
}

class MediaModeParseTest {
    private fun repo(mode: String?): DefaultDataRepository {
        val prefs = Mockito.mock(SharedPreferences::class.java)
        Mockito.`when`(prefs.getBoolean(Mockito.eq("pref_unrestricted_nsfw"), Mockito.anyBoolean())).thenReturn(true)
        Mockito.`when`(prefs.getString(Mockito.eq(MediaMode.PREF), Mockito.any())).thenReturn(mode)
        val ctx = Mockito.mock(Context::class.java)
        Mockito.`when`(ctx.getSharedPreferences(Mockito.any(), Mockito.anyInt())).thenReturn(prefs)
        return DefaultDataRepository(ctx)
    }

    private val image = """{"id":"i1","title":"pic","subreddit":"pics","domain":"i.redd.it","post_hint":"image",
        "url":"https://i.redd.it/big.jpg","preview":{"images":[{"source":{"url":"https://preview.redd.it/big.jpg?a=1&amp;b=2","width":4000,"height":3000},
        "resolutions":[{"url":"https://preview.redd.it/s.jpg","width":320},{"url":"https://preview.redd.it/m.jpg?x=1&amp;y=2","width":960},{"url":"https://preview.redd.it/l.jpg","width":1920}]}]}}"""
    private val gif = """{"id":"g1","title":"gif","subreddit":"gifs","domain":"i.imgur.com","url":"https://i.imgur.com/abc1234.gifv",
        "preview":{"images":[{"source":{"url":"https://preview.redd.it/x.jpg"}}]}}"""

    @Test fun `images only appear in All mode, at a screen-sized rendition`() {
        assertNull(repo(null).parseRedditPost(JSONObject(image)))
        assertNull(repo(MediaMode.VIDEOS).parseRedditPost(JSONObject(image)))
        val post = repo(MediaMode.ALL).parseRedditPost(JSONObject(image))!!
        assertEquals("https://preview.redd.it/m.jpg?x=1&y=2", post.imageUrl) // widest rendition <= 1080, entities decoded
        assertEquals(true, post.isImage)
        assertEquals("", post.videoUrl)
    }

    @Test fun `gifs are kept by default and dropped in Videos mode`() {
        assertEquals("https://i.imgur.com/abc1234.mp4", repo(null).parseRedditPost(JSONObject(gif))?.videoUrl)
        assertEquals(true, repo(MediaMode.GIFS).parseRedditPost(JSONObject(gif))?.isGif)
        assertNull(repo(MediaMode.VIDEOS).parseRedditPost(JSONObject(gif)))
        assertNotNull(repo(MediaMode.ALL).parseRedditPost(JSONObject(gif)))
    }

    @Test fun `galleries and animated gif files are never shown as stills`() {
        assertNull(repo(MediaMode.ALL).parseRedditPost(JSONObject(image.replace("\"post_hint\"", "\"is_gallery\":true,\"post_hint\""))))
        assertNull(repo(MediaMode.ALL).parseRedditPost(JSONObject(image.replace("big.jpg\",\"preview", "big.gif\",\"preview"))))
    }

    @Test fun `videos are unaffected by the mode`() {
        val v = """{"id":"a1","title":"t","subreddit":"videos","is_video":true,"secure_media":{"reddit_video":{"fallback_url":"https://v.redd.it/x/DASH_720.mp4","duration":12}}}"""
        MediaMode.options.forEach { assertNotNull(repo(it).parseRedditPost(JSONObject(v))) }
    }

    @Test fun `default mode keeps the old cache keys`() {
        assertEquals("", MediaMode.cacheSuffix(MediaMode.GIFS))
        assertNotEquals(MediaMode.cacheSuffix(MediaMode.VIDEOS), MediaMode.cacheSuffix(MediaMode.ALL))
    }
}
