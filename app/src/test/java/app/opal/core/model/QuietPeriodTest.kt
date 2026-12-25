package app.opal.core.model

import app.opal.core.data.OpalState
import app.opal.core.data.policyFor
import app.opal.core.policy.PolicyEngine
import app.opal.core.service.SessionTracker
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class QuietPeriodTest {
    private val cn = ZoneId.of("Asia/Shanghai")
    private val daily = QuietPeriod("lunch", 720, 780, QuietRepeat.DAILY)
    private val once = QuietPeriod("tonight", 1380, 60, QuietRepeat.ONCE, LocalDate.of(2026, 12, 31))
    private fun ms(s: String, zone: ZoneId = cn) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private fun QuietPeriod.active(s: String) = listOf(this).quietUntil(ms(s), cn) != null

    @Test fun legacyStateDoesNotSuppressAnything() {
        assertTrue(OpalState().quietPeriods.isEmpty())
        assertNull(emptyList<QuietPeriod>().quietUntil(0L))
        assertFalse(daily.copy(enabled = false).active("2026-02-23T12:20"))
    }

    @Test fun startIsInclusiveAndEndIsExclusive() {
        assertFalse(daily.active("2026-12-25T11:59:59.999"))
        assertTrue(daily.active("2026-12-25T12:00"))
        assertTrue(daily.active("2026-12-26T12:59:59.999"))
        assertFalse(daily.active("2026-12-26T13:00"))
    }

    @Test fun onceSurvivesMidnightAndExpiresPermanently() {
        assertFalse(once.active("2026-12-31T00:30"))
        assertTrue(once.active("2026-12-31T23:00"))
        assertTrue(once.active("2027-01-01T00:59"))
        assertFalse(once.expired(ms("2027-01-01T00:59"), cn))
        assertTrue(once.expired(ms("2027-01-01T01:00"), cn))
        assertFalse(once.active("2027-01-01T23:00"))
        assertFalse(once.active("2027-12-31T23:00"))
    }

    @Test fun overnightIsOwnedByFriday() {
        val rule = QuietPeriod("fri", 1380, 420, QuietRepeat.WEEKDAYS)
        assertTrue(rule.active("2026-12-26T06:59"))
        assertFalse(rule.active("2026-12-26T07:00"))
        assertFalse(rule.active("2026-12-28T04:00"))
    }

    @Test fun holidayIncludesOfficialBreakAndWorkdayIncludesWeekendShift() {
        val work = daily.copy(repeat = QuietRepeat.WORKDAYS)
        val holidays = daily.copy(repeat = QuietRepeat.HOLIDAYS)
        val weekday = daily.copy(repeat = QuietRepeat.WEEKDAYS)
        assertTrue(work.active("2026-02-14T12:30"))
        assertFalse(weekday.active("2026-02-14T12:30"))
        assertFalse(work.active("2026-02-16T12:30"))
        assertTrue(weekday.active("2026-02-16T12:30"))
        assertTrue(holidays.active("2026-02-16T12:30"))
        assertFalse(holidays.active("2026-03-01T12:30"))
        assertTrue(holidays.copy(startMinute = 1380, endMinute = 60).active("2026-02-24T00:30"))
        assertFalse(holidays.active("2035-10-01T12:30"))
        assertFalse(work.active("2035-10-01T12:30"))
    }

    @Test fun allDayAndOverlapsRecheckAtLatestCurrentEnd() {
        val periods = listOf(daily, daily.copy(id = "a", endMinute = 840), daily.copy(id = "b", startMinute = 840, endMinute = 960))
        assertEquals(ms("2026-12-25T14:00"), periods.quietUntil(ms("2026-12-25T12:30"), cn))
        assertEquals(ms("2026-12-25T16:00"), periods.quietUntil(ms("2026-12-25T14:00"), cn))
        val all = once.copy(startMinute = 0, endMinute = 1440)
        assertTrue(all.active("2026-12-31T23:59:59.999"))
        assertFalse(all.active("2027-01-01T00:00"))
    }

    @Test fun followsLocalTimeIncludingDaylightSaving() {
        val ny = ZoneId.of("America/New_York")
        val t = ms("2026-12-25T12:30")
        assertNull(listOf(daily).quietUntil(t, ny))
        val period = daily.copy(startMinute = 0, endMinute = 1440)
        val start = ms("2026-03-08T00:00", ny)
        assertEquals(start + 23 * 3_600_000L, listOf(period).quietUntil(start, ny))
    }

    @Test fun invalidPeriodsDoNotBecomeUnintendedAllDay() {
        for ((a, b) in listOf(10 to 10, 1440 to 20, 3 to 1440, -1 to 10, 3 to -1)) {
            assertThrows(IllegalArgumentException::class.java) { daily.copy(startMinute = a, endMinute = b) }
        }
        assertThrows(IllegalArgumentException::class.java) { once.copy(onceDate = null) }
        assertThrows(IllegalArgumentException::class.java) { daily.copy(onceDate = LocalDate.now()) }
    }

    @Test fun quietPrecedesRecurringBlockAndExhaustedBudget() {
        val state = OpalState(
            apps = listOf(ManagedApp("pkg", "sample", dailyLimit = 0)),
            schedules = listOf(ScheduleWindow(1, startMinute = 0, endMinute = 1439)),
            quietPeriods = listOf(daily)
        )
        val engine = PolicyEngine()
        fun check(time: String) = engine.evaluate("pkg", state.policyFor("pkg", ms("2026-12-25T" + time), cn))
        assertTrue(check("11:59") is Decision.Block)
        assertEquals(Decision.Allow(DecisionReason.QUIET_PERIOD), check("12:00"))
        assertTrue(check("13:00") is Decision.Block)
    }

    @Test fun quietDoesNotCreateExtraPausesOrResetDuration() {
        val sessions = SessionTracker()
        sessions.begin("pkg", 100, 1000)
        sessions.begin("pkg", 400, 1300)
        assertEquals(900L, sessions.end(1000)?.durationMs)
        assertNull(sessions.end(1200))
    }
}
