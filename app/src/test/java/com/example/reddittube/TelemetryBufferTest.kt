package com.lean.reddittube

import com.lean.reddittube.util.AdaptiveCacheEngine
import com.lean.reddittube.util.MediaCacheManager
import com.lean.reddittube.util.PerfParams
import com.lean.reddittube.util.adaptiveBuffers
import com.lean.reddittube.util.nextStallRatio
import org.junit.Assert.*
import org.junit.Test

class TelemetryBufferTest {

    @Test
    fun loadControl_acceptsAllRanges() {
        // DefaultLoadControl throws when a playback buffer is above the minimum, or the minimum above the maximum
        for (max in listOf(0, 3000, 4000, 8000, 12000, 20000))
            for (play in listOf(250, 300, 1000))
                for (rebuffer in listOf(600, 800, 2500))
                    MediaCacheManager.getAdaptiveLoadControl(play, rebuffer, max)
    }

    @Test
    fun buffers_withoutStalls_keepDefaults() {
        val ratio = nextStallRatio(0f, watchMs = 2000, stallMs = 0)
        assertEquals(PerfParams(300, 800, 12000), adaptiveBuffers(ratio, isLowRam = false, isThrottled = false))
    }

    @Test
    fun buffers_growWithStalls_withinBounds() {
        val some = adaptiveBuffers(nextStallRatio(0f, watchMs = 2000, stallMs = 1000), isLowRam = false, isThrottled = false)
        assertTrue("$some", some.bufferPlayMs in 301..999 && some.bufferRebufferMs in 801..2499 && some.bufferMaxMs in 12001..19999)

        var ratio = 0f
        repeat(100) { ratio = nextStallRatio(ratio, watchMs = 2000, stallMs = 60_000) }
        assertTrue("$ratio", ratio in 0.05f..1f)
        assertEquals(PerfParams(1000, 2500, 20000), adaptiveBuffers(ratio, isLowRam = false, isThrottled = false))
        assertEquals(PerfParams(1000, 2500, 12000), adaptiveBuffers(ratio, isLowRam = true, isThrottled = false))
        assertEquals(PerfParams(250, 600, 8000), adaptiveBuffers(ratio, isLowRam = false, isThrottled = true))
    }

    @Test
    fun stallRatio_decaysWithWatchTimeOnly() {
        assertEquals(0.5f, nextStallRatio(0.5f, watchMs = 0, stallMs = 1000), 0f)
        assertEquals(0.5f / Math.E.toFloat(), nextStallRatio(0.5f, watchMs = 60_000, stallMs = 0), 0.001f)
        val after = nextStallRatio(0.5f, watchMs = 1_200_000, stallMs = 0)
        assertEquals(PerfParams(), adaptiveBuffers(after, isLowRam = false, isThrottled = false))
    }

    @Test
    fun testAdaptiveCacheEngineProtectedKeys() {
        val cache = AdaptiveCacheEngine<String, String>(
            lowerBound = 2,
            upperBound = 2,
            isProtectedKey = { key -> key.startsWith("protected_") }
        )

        cache["protected_1"] = "val1"
        cache["item_2"] = "val2"
        cache["item_3"] = "val3" // Triggers eviction

        // Test 10: Protected cache keys are not evicted
        assertTrue("protected_1 must remain in cache", cache.containsKey("protected_1"))
        assertEquals(2, cache.size())
    }
}
