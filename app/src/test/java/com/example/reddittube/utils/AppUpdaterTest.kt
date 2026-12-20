package com.lean.reddittube.utils

import org.junit.Assert.assertEquals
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

class AppUpdaterScheduleTest {
    private val day = 24L * 60 * 60 * 1000

    @Test fun `auto check respects the toggle and the chosen frequency`() {
        assertTrue(AppUpdater.isDue(true, "Daily", 0L, 2 * day))
        assertFalse(AppUpdater.isDue(true, "Daily", day, day + day / 2))
        assertFalse(AppUpdater.isDue(false, "Daily", 0L, 100 * day)) // toggle off never checks
        assertFalse(AppUpdater.isDue(true, "Weekly", 0L, 6 * day))
        assertTrue(AppUpdater.isDue(true, "Weekly", 0L, 8 * day))
        assertFalse(AppUpdater.isDue(true, "Monthly", 0L, 29 * day))
        assertTrue(AppUpdater.isDue(true, "Monthly", 0L, 31 * day))
    }
}

class AppUpdaterNotesTest {
    @Test fun `release body becomes plain notes without the sponsor block or download table`() {
        val body = "### Support Our Work\n\nPlease [sponsor](https://x.y).\n\n## RdTube 1.2.0\n\n---\n\n### Added\n- **Updates (#37)**: checks daily.\n\n### Downloads\n\n| File |\n| a |"
        val notes = AppUpdater.cleanNotes(body)
        assertEquals("Added\n\u2022 Updates (#37): checks daily.", notes)
    }
}
