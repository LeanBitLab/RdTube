package com.lean.reddittube.utils

import com.lean.reddittube.data.RedditPost
import org.json.JSONObject
import org.junit.Test

class PostJsonTest {
    @Test
    fun `a saved post keeps its 18+ mark`() {
        val post = RedditPost("1", "t", "test", "author", 1, "/r/test/1", "url", "url", "", "", over18 = true)
        assert(JSONObject(post.toJson().toString()).toRedditPost() == post)
    }

    @Test
    fun `a post saved by an older version has no mark`() {
        assert(!JSONObject("""{"id":"1"}""").toRedditPost().over18)
    }
}
