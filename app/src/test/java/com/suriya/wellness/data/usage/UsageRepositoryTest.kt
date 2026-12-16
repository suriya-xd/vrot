package com.suriya.wellness.data.usage

import com.suriya.wellness.core.Clock
import com.suriya.wellness.core.DispatcherProvider
import com.suriya.wellness.data.db.DailyUsageEntity
import com.suriya.wellness.data.db.HourlyUsageEntity
import com.suriya.wellness.data.db.UsageDao
import com.suriya.wellness.data.usage.UsageEventTypes.ACTIVITY_PAUSED
import com.suriya.wellness.data.usage.UsageEventTypes.ACTIVITY_RESUMED
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class UsageRepositoryTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val zone = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 12, 13)
    private val yesterday = today.minusDays(1)
    private fun at(date: LocalDate, h: Int, m: Int) = LocalDateTime.of(date, LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()

    private val clock = object : Clock {
        var now = at(today, 12, 0)
        override fun nowMillis() = now
        override fun elapsedRealtime() = 0L
        override fun zone(): ZoneId = zone
    }

    private class FakeSource(var events: List<UsageEvent>) : UsageEventSource {
        var calls = 0
        override fun events(from: Long, to: Long): List<UsageEvent> {
            calls++
            return events.filter { it.timeMillis in from until to }
        }
    }

    private class FakeDao : UsageDao {
        val daily = mutableListOf<DailyUsageEntity>()
        val hourly = mutableListOf<HourlyUsageEntity>()
        override suspend fun dailyBetween(from: String, to: String) = daily.filter { it.date in from..to }
        override suspend fun hourlyFor(date: String) = hourly.filter { it.date == date }
        override suspend fun deleteDaily(date: String) { daily.removeAll { it.date == date } }
        override suspend fun deleteHourly(date: String) { hourly.removeAll { it.date == date } }
        override suspend fun insertDaily(rows: List<DailyUsageEntity>) { daily += rows }
        override suspend fun insertHourly(rows: List<HourlyUsageEntity>) { hourly += rows }
    }

    private class FakeBookmark(var date: LocalDate? = null) : RollupBookmark {
        override suspend fun rolledUpThrough() = date
        override suspend fun setRolledUpThrough(date: LocalDate) { this.date = date }
    }

    private fun ev(pkg: String, type: Int, time: Long) = UsageEvent(pkg, "$pkg.Main", type, time)

    private val events = listOf(
        // Yesterday 23:40 → today 00:10 crosses midnight.
        ev("a", ACTIVITY_RESUMED, at(yesterday, 23, 40)), ev("a", ACTIVITY_PAUSED, at(today, 0, 10)),
        ev("b", ACTIVITY_RESUMED, at(today, 9, 0)), ev("b", ACTIVITY_PAUSED, at(today, 9, 30)),
    )

    private fun repo(
        source: UsageEventSource,
        dao: UsageDao,
        bookmark: RollupBookmark,
        access: Boolean = true,
        dispatcher: CoroutineDispatcher,
    ) = UsageRepository(
        source, dao, { emptySet() }, { access }, bookmark, clock,
        object : DispatcherProvider {
            override val main = dispatcher
            override val io = dispatcher
            override val default = dispatcher
        },
    )

    @Test
    fun `rollup persists finished days and advances the bookmark`() = runTest(testDispatcher) {
        val dao = FakeDao()
        val bookmark = FakeBookmark()
        repo(FakeSource(events), dao, bookmark, dispatcher = testDispatcher).rollUp()

        assertEquals(yesterday, bookmark.date)
        val stored = dao.daily.filter { it.date == yesterday.toString() }
        assertEquals(listOf("a"), stored.map { it.packageName })
        assertEquals(20L * 60_000, stored.single().foregroundMs)
        // Today is never persisted.
        assertTrue(dao.daily.none { it.date == today.toString() })
    }

    @Test
    fun `rollup is a no-op once up to date`() = runTest(testDispatcher) {
        val source = FakeSource(events)
        repo(source, FakeDao(), FakeBookmark(yesterday), dispatcher = testDispatcher).rollUp()
        assertEquals(0, source.calls)
    }

    @Test
    fun `rollup without usage access stores nothing`() = runTest(testDispatcher) {
        val dao = FakeDao()
        val bookmark = FakeBookmark()
        repo(FakeSource(events), dao, bookmark, access = false, dispatcher = testDispatcher).rollUp()
        assertEquals(null, bookmark.date)
        assertTrue(dao.daily.isEmpty())
    }

    @Test
    fun `today is live and past days come from Room after the events are gone`() = runTest(testDispatcher) {
        val dao = FakeDao()
        val source = FakeSource(events)
        val repo = repo(source, dao, FakeBookmark(), dispatcher = testDispatcher)

        val todayUsage = repo.day(today)
        assertEquals(10L * 60_000, todayUsage.apps.getValue("a").foregroundMs)
        assertEquals(30L * 60_000, todayUsage.apps.getValue("b").foregroundMs)

        repo.rollUp()
        source.events = emptyList() // Android trimmed its log.
        val past = repo.day(yesterday)
        assertEquals(20L * 60_000, past.apps.getValue("a").foregroundMs)
        assertEquals(mapOf(23 to 20L * 60_000), past.apps.getValue("a").hourlyMs)
    }

    @Test
    fun `days covers the whole range with today live and future days empty`() = runTest(testDispatcher) {
        val repo = repo(FakeSource(events), FakeDao(), FakeBookmark(), dispatcher = testDispatcher)
        val week = repo.days(today.minusDays(5), today.plusDays(1))
        assertEquals(7, week.size)
        assertEquals(20L * 60_000, week[4].totalMs) // yesterday
        assertEquals(40L * 60_000, week[5].totalMs) // today: 10 + 30 min
        assertEquals(0L, week[6].totalMs)
    }
}
