package com.suriya.wellness.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ForegroundTrackerTest {
    private val tracker = ForegroundTracker { setOf("com.android.systemui", "com.google.android.inputmethod.latin") }

    @Test
    fun `reports changes between apps`() {
        assertEquals(ForegroundTracker.Change(null, "yt", 1), tracker.onWindowStateChanged("yt", 1))
        assertNull(tracker.onWindowStateChanged("yt", 2))
        assertEquals(ForegroundTracker.Change("yt", "launcher", 3), tracker.onWindowStateChanged("launcher", 3))
        assertEquals("launcher", tracker.current)
        assertEquals(3L, tracker.since)
    }

    @Test
    fun `notification shade and keyboard do not count as leaving`() {
        tracker.onWindowStateChanged("yt", 1)
        assertNull(tracker.onWindowStateChanged("com.android.systemui", 2))
        assertNull(tracker.onWindowStateChanged("com.google.android.inputmethod.latin", 3))
        assertEquals("yt", tracker.current)
    }

    @Test
    fun `a popup from another app does not count as leaving while the app keeps focus`() {
        tracker.onWindowStateChanged("yt", 1)
        assertNull(tracker.onWindowStateChanged("com.oem.sidebar", 2, focused = "yt"))
        assertEquals("yt", tracker.current)
        // Really gone: focus moved too, or can't be read.
        assertEquals("chat", tracker.onWindowStateChanged("chat", 3, focused = "chat")?.to)
        assertEquals("yt", tracker.onWindowStateChanged("yt", 4, focused = null)?.to)
    }
}
