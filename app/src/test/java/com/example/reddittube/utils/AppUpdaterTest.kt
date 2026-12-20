package com.lean.reddittube.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test fun `newer versions`() {
        assertTrue(AppUpdater.isNewer("v1.1.2", "1.1.1"))
        assertTrue(AppUpdater.isNewer("v1.2.0", "1.1.9"))
        assertTrue(AppUpdater.isNewer("v2.0", "1.9.9"))
        assertTrue(AppUpdater.isNewer("v1.10.0", "1.9.0")) // numeric, not text, compare
    }

    @Test fun `same or older is not an update`() {
        assertFalse(AppUpdater.isNewer("v1.1.1", "1.1.1"))
        assertFalse(AppUpdater.isNewer("v1.1", "1.1.0"))
        assertFalse(AppUpdater.isNewer("v1.0.9", "1.1.0"))
    }
}
