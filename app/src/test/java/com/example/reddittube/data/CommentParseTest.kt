package com.lean.reddittube.data

import com.lean.reddittube.ui.main.components.tallRowScroll
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommentParseTest {
    private fun comment(body: String, media: String? = null) = parseComment(
        JSONObject().put("id", "a").put("body", body).apply { if (media != null) put("media_metadata", JSONObject(media)) }
    )

    private val photo = """"abc":{"status":"valid","e":"Image","p":[{"u":"https://preview.redd.it/abc.jpeg?width=320&amp;s=1","x":320,"y":240},
        {"u":"https://preview.redd.it/abc.jpeg?width=960&amp;s=2","x":960,"y":720}],"s":{"u":"https://preview.redd.it/abc.jpeg?s=3","x":4000,"y":3000}}"""
    private val gif = """"giphy|xyz":{"status":"valid","e":"AnimatedImage","s":{"gif":"https://external-preview.redd.it/g.gif?s=1","x":200,"y":150}}"""

    @Test
    fun imageLinkBecomesAnImageAndLeavesTheText() {
        val c = comment("look\n\nhttps://preview.redd.it/abc.jpeg?width=4000&format=pjpg&s=3", "{$photo}")!!
        assertEquals("look", c.body)
        assertEquals(listOf(CommentImage("https://preview.redd.it/abc.jpeg?width=320&s=1", 4000, 3000)), c.images)
    }

    @Test
    fun gifOnlyCommentKeepsTheGif() {
        val c = comment("![gif](giphy|xyz|downsized)", "{$gif}")!!
        assertEquals("", c.body)
        assertEquals("https://external-preview.redd.it/g.gif?s=1", c.images.single().url)
    }

    @Test
    fun giphyMarkedInvalidByRedditStillShows() {
        val c = comment("![gif](giphy|XeV8)", """{"giphy|XeV8":{"status":"invalid"}}""")!!
        assertEquals("", c.body)
        assertEquals("https://i.giphy.com/media/XeV8/200_s.gif", c.images.single().url)
    }

    @Test
    fun captionStaysAndImagesFollowTheTextOrder() {
        val c = comment("![gif](giphy|xyz) and [my cat](https://preview.redd.it/abc.jpeg?s=3)", "{$photo,$gif}")!!
        assertEquals("and my cat", c.body)
        assertEquals(listOf(200, 4000), c.images.map { it.width })
    }

    @Test
    fun plainAndBrokenMediaKeepTheirText() {
        assertEquals("see https://example.com/a.png", comment("see https://example.com/a.png")!!.body)
        val failed = comment("![img](abc)", """{"abc":{"status":"failed"}}""")!!
        assertEquals("![img](abc)", failed.body)
        assertEquals(0, failed.images.size)
        assertNull(comment("[removed]"))
    }

    @Test
    fun uploadedVideoLinkBecomesALabel() {
        val link = "https://reddit.com/link/19uv9rddcgfdx/video/5jy21qx3xjai1/player"
        val media = """{"5jy21qx3xjai1":{"status":"valid","e":"RedditVideo","x":720,"y":1280}}"""
        assertEquals("[Video]", comment(link, media)!!.body)
        assertEquals("before [Video] after", comment("before $link after", media)!!.body)
        assertEquals("my dog [Video]", comment("[my dog]($link)", media)!!.body)
        assertEquals("https://reddit.com/r/aww/comments/abc", comment("https://reddit.com/r/aww/comments/abc")!!.body)
    }

    @Test
    fun tallRowScrollsToItsEndsThenLetsFocusMove() {
        assertEquals(0, tallRowScroll(500, 900, 0, 1000, down = true)) // fits the list: focus handles it
        assertEquals(750, tallRowScroll(0, 2000, 0, 1000, down = true))
        assertEquals(250, tallRowScroll(-750, 2000, 0, 1000, down = true))
        assertEquals(0, tallRowScroll(-1000, 2000, 0, 1000, down = true))
        assertEquals(-750, tallRowScroll(-1000, 2000, 0, 1000, down = false))
        assertEquals(0, tallRowScroll(0, 2000, 0, 1000, down = false))
    }
}
