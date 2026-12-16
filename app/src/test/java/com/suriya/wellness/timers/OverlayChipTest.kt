package com.suriya.wellness.timers

import android.accessibilityservice.AccessibilityService
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.concurrent.thread

/** GuardService works on a background thread, but Android only allows windows on one with a Looper. */
@RunWith(RobolectricTestRunner::class)
class OverlayChipTest {
    class FakeService : AccessibilityService() {
        override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
        override fun onInterrupt() = Unit
    }

    @Test
    fun `showing and hiding from the engine thread does not crash`() {
        val chip = OverlayChip(Robolectric.setupService(FakeService::class.java))
        var failure: Throwable? = null
        thread {
            failure = runCatching {
                chip.show(10_000)
                chip.show(9_000)
                chip.hide()
            }.exceptionOrNull()
        }.join()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(failure?.stackTraceToString(), failure)
    }
}
