package com.lean.reddittube.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbnailMemoryTest {
    private val mb = 1024 * 1024

    @Test
    fun budgetFollowsMemoryClassWithinLimits() {
        assertEquals(16 * mb, thumbnailCacheBytes(0, lowRam = false))
        assertEquals(16 * mb, thumbnailCacheBytes(128, lowRam = true))
        assertEquals(24 * mb, thumbnailCacheBytes(192, lowRam = false))
        assertEquals(32 * mb, thumbnailCacheBytes(256, lowRam = false))
        assertEquals(16 * mb, thumbnailCacheBytes(256, lowRam = true))
        assertEquals(48 * mb, thumbnailCacheBytes(512, lowRam = false))
    }

    @Test
    fun sampleShrinksToTheCell() {
        assertEquals(2, thumbnailSample(1280, 720, 1, 480, 270))
        assertEquals(4, thumbnailSample(1280, 720, 1, 320, 180))
    }

    @Test
    fun bothSidesMustStillCoverTheCell() {
        assertEquals(1, thumbnailSample(1280, 500, 1, 480, 270))
        assertEquals(1, thumbnailSample(500, 1280, 1, 480, 270))
        assertEquals(1, thumbnailSample(1280, 720, 1, 641, 360))
    }

    @Test
    fun neverBelowTheQualitySetting() {
        assertEquals(5, thumbnailSample(1280, 720, 5, 480, 270))
        assertEquals(3, thumbnailSample(640, 360, 3, 1080, 608))
    }

    @Test
    fun unknownSizesKeepTheQualitySetting() {
        assertEquals(3, thumbnailSample(1280, 720, 3, 0, 270))
        assertEquals(3, thumbnailSample(1280, 720, 3, 480, 0))
        assertEquals(1, thumbnailSample(-1, -1, 1, 480, 270))
        assertEquals(1, thumbnailSample(0, 0, 1, 480, 270))
    }
}
