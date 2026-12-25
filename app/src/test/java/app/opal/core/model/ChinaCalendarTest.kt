package app.opal.core.model

import java.time.LocalDate
import java.time.Year
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChinaCalendarTest {
    @Test fun shiftsAreWorkdaysAndOrdinaryWeekendsMatchNeitherRule() {
        for (date in listOf("2024-02-04", "2025-02-08", "2026-01-04", "2027-01-31", "2027-10-09")) {
            assertTrue(date, ChinaCalendar.isWorkday(LocalDate.parse(date)))
            assertFalse(date, ChinaCalendar.isHoliday(LocalDate.parse(date)))
        }
        val saturday = LocalDate.of(2026, 3, 7)
        assertFalse(ChinaCalendar.isHoliday(saturday))
        assertFalse(ChinaCalendar.isWorkday(saturday))
    }

    @Test fun rangesIncludeLinkedWeekendsAndCrossMonthBoundaries() {
        for (date in listOf("2024-06-08", "2025-01-31", "2025-02-01", "2025-06-02", "2026-02-22", "2027-09-15")) {
            assertTrue(date, ChinaCalendar.isHoliday(LocalDate.parse(date)))
            assertFalse(date, ChinaCalendar.isWorkday(LocalDate.parse(date)))
        }
        for (date in listOf("2024-02-09", "2024-02-29", "2025-02-05", "2026-02-24", "2027-09-16")) {
            assertTrue(date, ChinaCalendar.isWorkday(LocalDate.parse(date)))
        }
    }

    @Test fun eachPublishedDayBelongsToAtMostOneCategory() {
        val totals = mapOf(2024 to (30 to 251), 2025 to (28 to 248), 2026 to (33 to 248), 2027 to (29 to 248))
        for ((year, expected) in totals) {
            assertTrue(ChinaCalendar.isCovered(year))
            val days = (1..Year.of(year).length()).map { LocalDate.ofYearDay(year, it) }
            assertFalse(days.any { ChinaCalendar.isHoliday(it) && ChinaCalendar.isWorkday(it) })
            assertEquals(year.toString(), expected, days.count(ChinaCalendar::isHoliday) to days.count(ChinaCalendar::isWorkday))
        }
    }

    @Test fun unpublishedYearsNeverSuppressProtection() {
        for (year in listOf(2023, ChinaCalendar.lastYear + 1)) {
            assertFalse(ChinaCalendar.isCovered(year))
            for (day in 1..7) {
                val date = LocalDate.of(year, 1, day)
                assertFalse(ChinaCalendar.isHoliday(date))
                assertFalse(ChinaCalendar.isWorkday(date))
            }
        }
    }
}
