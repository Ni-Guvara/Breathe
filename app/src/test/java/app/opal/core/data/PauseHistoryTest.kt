package app.opal.core.data

import app.opal.core.model.BlockKind
import app.opal.core.model.Decision
import app.opal.core.model.ManagedApp
import app.opal.core.model.OpenAttempt
import app.opal.core.model.OpenOutcome
import app.opal.core.model.ScheduleWindow
import app.opal.core.policy.PolicyEngine
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseHistoryTest {
    private fun pause(id: Long) = OpenAttempt(
        id, "a", startedAt = id, outcome = OpenOutcome.PAUSE_SHOWN, blockKind = BlockKind.INTERVENTION
    )

    @Test fun repeatedFocusOnlyReadsTheNewestEntry() {
        var reads = 0
        val history = object : AbstractList<OpenAttempt>() {
            override val size = 20_000
            override fun get(index: Int): OpenAttempt {
                reads++
                return pause(index.toLong())
            }
        }
        val state = OpalState(attempts = history)
        assertSame(state, state.withConfirmedPause(pause(19_999)))
        assertEquals(1, reads)
    }

    @Test fun restoredOrAlreadyResolvedIdsRemainUniqueEvenAfterAnotherSession() {
        val first = pause(15).copy(outcome = OpenOutcome.CONTINUED)
        val restored = OpalState(attempts = listOf(first, pause(18), OpenAttempt(packageName = "b", startedAt = 20)))
        assertSame(restored, restored.withConfirmedPause(pause(15)))
        assertSame(restored, restored.withConfirmedPause(pause(18)))
        assertEquals(pause(19), restored.withConfirmedPause(pause(19)).attempts.last())
        assertEquals(3, restored.attempts.size)
    }

    @Test fun bothEntryTypesKeepTheLatestTwentyThousandWithoutMutatingOlderStates() {
        val state = OpalState(attempts = List(19_999) { pause(it + 1L) })
        val full = state.withConfirmedPause(pause(20_000))
        val next = full.withConfirmedPause(pause(20_001))
        val session = OpenAttempt(packageName = "b", startedAt = 22_000)
        val latest = next.withAttempt(session).withAttempt(session.copy(startedAt = 23_000))
        assertEquals(19_999, state.attempts.size)
        assertEquals(20_000, full.attempts.size)
        assertEquals(1L, full.attempts.first().id)
        assertEquals(20_000, next.attempts.size)
        assertEquals(2L, next.attempts.first().id)
        assertEquals(20_000, latest.attempts.size)
        assertEquals(4L, latest.attempts.first().id)
        assertEquals(listOf(22_000L, 23_000L), latest.attempts.takeLast(2).map { it.startedAt })
    }

    @Test fun settlingOnePauseDoesNotModifyOtherEntriesAndNoOpsReuseHistory() {
        val initial = listOf(pause(1), pause(2), pause(3))
        val after = initial.withPauseOutcome(2, OpenOutcome.DISMISSED)
        assertEquals(listOf(initial[0], initial[1].copy(outcome = OpenOutcome.DISMISSED), initial[2]), after)
        assertEquals(OpenOutcome.PAUSE_SHOWN, initial[1].outcome)
        assertSame(after, after.withPauseOutcome(null, OpenOutcome.CONTINUED))
        assertSame(after, after.withPauseOutcome(2, OpenOutcome.CONTINUED))
        assertSame(after, after.withPauseOutcome(7, OpenOutcome.DISMISSED))
        assertEquals(OpenOutcome.CONTINUED, after.withPauseOutcome(3, OpenOutcome.CONTINUED).last().outcome)
    }

    @Test fun onePackageSnapshotEvaluatesLimitsAtTheDecisionDateAndKeepsSchedulePrecedence() {
        val now = Instant.parse("2026-03-28T16:00:00Z").toEpochMilli()
        val zone = ZoneId.of("Asia/Shanghai")
        val state = OpalState(
            apps = listOf(ManagedApp("a", "A", dailyLimit = 2), ManagedApp("b", "B")),
            dailyUsage = mapOf("a@2026-03-28" to 1, "a@2026-03-29" to 2, "b@2026-03-29" to 5)
        )
        val engine = PolicyEngine()
        val snapshot = state.policyFor("a", now, zone)
        assertEquals(setOf("a"), snapshot.apps.keys)
        assertEquals(mapOf("a" to 2), snapshot.dailyUsed)
        assertEquals(BlockKind.DAILY_BUDGET, (engine.evaluate("a", snapshot) as Decision.Block).kind)
        assertTrue(engine.evaluate("a", state.policyFor("a", now - 1, zone)) is Decision.Intervene)
        assertTrue(engine.evaluate("b", state.policyFor("b", now, zone)) is Decision.Intervene)
        assertTrue(engine.evaluate("absent", state.policyFor("absent", now, zone)) is Decision.Allow)
        val blocked = state.copy(schedules = listOf(ScheduleWindow(1, startMinute = 0, endMinute = 30)))
        assertEquals(BlockKind.RECURRING_BLOCK, (engine.evaluate("a", blocked.policyFor("a", now, zone)) as Decision.Block).kind)
    }
}
