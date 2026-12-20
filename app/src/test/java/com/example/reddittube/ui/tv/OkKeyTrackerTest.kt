package com.lean.reddittube.ui.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class OkKeyTrackerTest {
    @Test fun `short press taps on key up`() {
        val t = OkKeyTracker()
        assertEquals(OkAction.None, t.onKey(true, 0, false))
        assertEquals(OkAction.Tap, t.onKey(false, 0, false))
    }

    @Test fun `held key with repeats opens the panel once and no tap follows`() {
        val t = OkKeyTracker()
        t.onKey(true, 0, false)
        assertEquals(OkAction.OpenPanel, t.onKey(true, 1, false))
        assertEquals(OkAction.None, t.onKey(true, 2, false))
        assertEquals(OkAction.None, t.onKey(false, 0, false))
    }

    @Test fun `remote that sends one long-press flagged event opens the panel`() {
        val t = OkKeyTracker()
        assertEquals(OkAction.OpenPanel, t.onKey(true, 0, true))
        assertEquals(OkAction.None, t.onKey(false, 0, false))
    }

    @Test fun `key up lost to the panel does not break the next short press`() {
        val t = OkKeyTracker()
        t.onKey(true, 1, false) // long press opened the panel, its key up never reached the canvas
        t.onKey(true, 0, false)
        assertEquals(OkAction.Tap, t.onKey(false, 0, false))
    }
}
