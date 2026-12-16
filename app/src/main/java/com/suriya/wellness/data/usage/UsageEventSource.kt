package com.suriya.wellness.data.usage

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Reads raw usage events. An interface so the repository can be tested with fake streams. */
interface UsageEventSource {
    fun events(from: Long, to: Long): List<UsageEvent>
}

class AndroidUsageEventSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : UsageEventSource {
    override fun events(from: Long, to: Long): List<UsageEvent> {
        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val events = manager.queryEvents(from, to) ?: return emptyList()
        val out = ArrayList<UsageEvent>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType in UsageEventTypes.RELEVANT) {
                out += UsageEvent(e.packageName, e.className, e.eventType, e.timeStamp)
            }
        }
        return out
    }
}
