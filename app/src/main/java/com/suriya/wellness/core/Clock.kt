package com.suriya.wellness.core

import android.os.SystemClock
import java.time.ZoneId
import javax.inject.Inject

/** Time source for everything in engine/ and data/, so day boundaries and timers are testable. */
interface Clock {
    /** Wall-clock UTC epoch millis. */
    fun nowMillis(): Long

    /** Monotonic millis since boot; immune to the user changing the clock. */
    fun elapsedRealtime(): Long

    /** The owner's current time zone; day keys use it at the time of the event. */
    fun zone(): ZoneId
}

class SystemClockSource @Inject constructor() : Clock {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
    override fun zone(): ZoneId = ZoneId.systemDefault()
}
