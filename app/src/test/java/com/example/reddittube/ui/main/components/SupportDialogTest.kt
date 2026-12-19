package com.lean.reddittube.ui.main.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportDialogTest {
    private val day = 24L * 60 * 60 * 1000

    @Test fun `shows once after an update`() {
        assertTrue(supportDialogDue(shownVersion = 11, currentVersion = 12, never = false, firstInstall = 0, lastUpdate = day))
        assertTrue(supportDialogDue(shownVersion = 0, currentVersion = 12, never = false, firstInstall = 0, lastUpdate = day))
    }

    @Test fun `not again for the same version`() {
        assertFalse(supportDialogDue(12, 12, false, 0, day))
    }

    @Test fun `never means never`() {
        assertFalse(supportDialogDue(11, 12, true, 0, day))
    }

    @Test fun `a fresh install is not an update, even with a few ms between the two times`() {
        assertFalse(supportDialogDue(0, 12, false, 1000, 1000))
        // positive control: the tolerance is what keeps this false
        assertFalse(supportDialogDue(0, 12, false, 1000, 1500))
        assertTrue(supportDialogDue(0, 12, false, 1000, 1000 + 2 * 60_000))
    }
}
