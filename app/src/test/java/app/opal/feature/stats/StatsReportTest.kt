package app.opal.feature.stats

import app.opal.core.model.BlockKind
import app.opal.core.model.OpenAttempt
import app.opal.core.model.OpenOutcome
import app.opal.core.model.aggregateUsage
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsReportTest {
    private val today = LocalDate.of(2026, 12, 22)
    private val start = today.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    private val session = OpenAttempt(packageName = "private.package", startedAt = start)
    private val pause = session.copy(id = 1, blockKind = BlockKind.INTERVENTION)

    @Test fun emptyWindowsHaveNoReportToShare() {
        for (days in listOf(7, 30, 365)) {
            val old = session.copy(startedAt = start - days * 86_400_000L, durationMs = 1_000)
            val report = aggregateUsage(listOf(old), days, ZoneOffset.UTC, today)
            assertFalse(report.totals.hasRecords)
            assertNull(report.totals.shareSummary())
            assertEquals("—", report.averageDuration)
        }
    }

    @Test fun oneContinueIsOnePauseAndNoDeclineEvenBeforeTheSessionEnds() {
        val report = aggregateUsage(
            listOf(pause.copy(outcome = OpenOutcome.CONTINUED)), 7, ZoneOffset.UTC, today
        )
        assertTrue(report.totals.hasRecords)
        assertEquals("—", report.averageDuration)
        assertEquals(
            listOf(
                "breathe · 近 7 天", "暂停 1 次", "主动放弃 0 次", "继续进入 1 次",
                "受管应用使用时长 0秒", "预计节省 0秒"
            ).joinToString("\n"),
            report.totals.shareSummary()
        )
    }

    @Test fun unansweredAndLegacyPausesDoNotInflateSavingsOrLeakIdentifiers() {
        val report = aggregateUsage(
            listOf(
                pause.copy(id = 0, outcome = OpenOutcome.DISMISSED),
                pause.copy(id = 1, outcome = OpenOutcome.PAUSE_SHOWN),
                pause.copy(id = 2, outcome = OpenOutcome.DISMISSED),
                session.copy(durationMs = 6_000)
            ), 30, ZoneOffset.UTC, today
        )
        assertEquals(2, report.totals.unresolved)
        assertEquals(1, report.totals.declined)
        assertEquals(30_000L, report.totals.savedMs)
        val summary = requireNotNull(report.totals.shareSummary())
        assertTrue(summary.contains("预计节省 30秒"))
        assertFalse(summary.contains(session.packageName))
        assertFalse(summary.contains(start.toString()))
        assertEquals(30, report.daily.trendPoints().size)
    }

    @Test fun aSessionCrossingIntoTheWindowShowsTimeWithoutInventingAnOpen() {
        val overlap = session.copy(startedAt = start - 6 * 86_400_000L - 5_000, durationMs = 8_000)
        val report = aggregateUsage(listOf(overlap), 7, ZoneOffset.UTC, today)
        assertTrue(report.totals.hasRecords)
        assertEquals("—", report.averageDuration)
        assertEquals(3_000L, report.totals.screenMs)
    }

    @Test fun partialMonthsInDifferentYearsHaveDistinctRangesAndKeepAllUsage() {
        val first = session.copy(startedAt = start - 364 * 86_400_000L, durationMs = 60_000)
        val last = session.copy(durationMs = 120_000)
        val report = aggregateUsage(listOf(first, last), 365, ZoneOffset.UTC, today)
        val points = report.daily.trendPoints()
        assertEquals(13, points.size)
        assertEquals("2025.12.23 – 12.31", dateRange(points.first().first, points.first().last))
        assertEquals("2026.12.1 – 12.22", dateRange(points.last().first, points.last().last))
        assertEquals(report.totals.screenMs, points.sumOf { it.durationMs })
    }

    @Test fun ninetySecondSessionsAreNotTruncatedInTheReportOrSharePreview() {
        val report = aggregateUsage(listOf(session.copy(durationMs = 90_000)), 7, ZoneOffset.UTC, today)
        assertEquals("1分30秒", report.averageDuration)
        assertTrue(requireNotNull(report.totals.shareSummary()).contains("受管应用使用时长 1分30秒"))
    }
}
