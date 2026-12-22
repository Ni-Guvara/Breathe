package app.opal.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class AnalyticsTest {
    private val today = LocalDate.parse("2026-11-25")
    private fun at(time: String) = Instant.parse(time).toEpochMilli()

    @Test fun aTimedSessionEndedByInterventionIsNotImpulsive() {
        val outcome = app.opal.core.policy.SessionAccounting.classify(59_931, false, 5_000, true)
        assertEquals(OpenOutcome.VALID, outcome)
    }

    @Test fun shortAndMidnightSpanningSessionsKeepTheirFullDuration() {
        val session = OpenAttempt(packageName = "a", startedAt = at("2026-11-24T23:59:55Z"), durationMs = 12_500)
        val report = aggregateUsage(listOf(session), 2, ZoneOffset.UTC, today)
        assertEquals(listOf(5_000L, 7_500L), report.daily.map { it.screenMs })
        assertEquals(report.totals.screenMs, report.apps.sumOf { it.screenMs })
        assertEquals(1, report.hours[23])

        val todayOnly = aggregateUsage(listOf(session), 1, ZoneOffset.UTC, today)
        assertEquals(7_500L, todayOnly.totals.screenMs)
        assertEquals(0, todayOnly.totals.opens)
    }

    @Test fun pausesNeverCountAsOpensAndOnlyExplicitDeclinesEstimateSavings() {
        val start = at("2026-11-25T20:00:00Z")
        val base = OpenAttempt(packageName = "a", startedAt = start, blockKind = BlockKind.INTERVENTION)
        val records = listOf(
            base.copy(outcome = OpenOutcome.DISMISSED), // legacy: unconfirmed choice
            base.copy(id = 1, outcome = OpenOutcome.DISMISSED),
            base.copy(id = 2, outcome = OpenOutcome.PAUSE_SHOWN),
            base.copy(id = 3, outcome = OpenOutcome.CONTINUED),
            OpenAttempt(packageName = "a", startedAt = start, durationMs = 2_300)
        )
        val report = aggregateUsage(records, 1, ZoneOffset.UTC, today)
        assertEquals(4, report.totals.pauses)
        assertEquals(1, report.totals.declined)
        assertEquals(1, report.totals.continued)
        assertEquals(1, report.totals.opens)
        assertEquals(2_300L, report.totals.screenMs)
        assertEquals(30_000L, report.totals.savedMs)
        assertEquals(1, report.hours.sum())
    }
}
