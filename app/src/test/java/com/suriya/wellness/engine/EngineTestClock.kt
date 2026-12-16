package com.suriya.wellness.engine

import com.suriya.wellness.core.Clock
import java.time.ZoneId

class EngineTestClock(var elapsed: Long = 1_000_000) : Clock {
    override fun nowMillis() = elapsed
    override fun elapsedRealtime() = elapsed
    override fun zone(): ZoneId = ZoneId.of("UTC")
}
