package app.opal.core.data

import app.opal.core.model.FrictionMode
import app.opal.core.model.ManagedApp
import app.opal.core.model.OpenAttempt
import app.opal.core.model.ScheduleWindow
import app.opal.core.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class FrictionUpdateTest {
    @Test fun applyingAModeUpdatesAllAppsAndTheDefaultWithoutChangingHistoryOrOtherRules() {
        val first = ManagedApp("a", "A", dailyLimit = 4, cooldownSeconds = 120, reason = "work")
        val second = ManagedApp(
            "b", "B", enabled = false, graceSeconds = 25,
            friction = FrictionMode.WAIT_10S, interventionMs = 10_000
        )
        val before = OpalState(
            apps = listOf(first, second),
            settings = UserSettings(validOpenThresholdMs = 8_000, setupCompletedAt = 123),
            schedules = listOf(ScheduleWindow(1, "a", startMinute = 600, endMinute = 660)),
            attempts = listOf(OpenAttempt(packageName = "a", startedAt = 100, durationMs = 400)),
            streakDays = 3,
            dailyUsage = mapOf("a@2026-11-25" to 2),
            lastOpenAt = mapOf("a" to 100L),
            reInterventionAt = mapOf("a" to 60_100L)
        )
        val mode = FrictionMode.WRITE_REASON
        val expected = before.copy(
            settings = before.settings.copy(defaultFriction = mode),
            apps = listOf(
                first.copy(friction = mode, interventionMs = 6_000),
                second.copy(friction = mode, interventionMs = 6_000)
            )
        )

        val after = before.withFriction(mode)

        assertEquals(expected, after)
        assertEquals(listOf(first, second), before.apps)
        assertEquals(after, after.withFriction(mode))
    }

    @Test fun noSelectedAppsOnlyChangesTheDefault() {
        val before = OpalState(
            settings = UserSettings(cooldownSeconds = 180),
            attempts = listOf(OpenAttempt(packageName = "removed", startedAt = 100))
        )
        val after = before.withFriction(FrictionMode.WAIT_10S)

        assertEquals(before.copy(settings = before.settings.copy(defaultFriction = FrictionMode.WAIT_10S)), after)
    }

    @Test fun removingAnAppClearsOnlyItsLiveTimersAndPreservesHistory() {
        val before = OpalState(
            apps = listOf(ManagedApp("a", "A"), ManagedApp("b", "B")),
            attempts = listOf(OpenAttempt(packageName = "a", startedAt = 100)),
            lastOpenAt = mapOf("a" to 100L, "b" to 200L),
            reInterventionAt = mapOf("a" to 500L, "b" to 600L)
        )
        val after = before.withoutApp("a")
        assertEquals(listOf("b"), after.apps.map { it.packageName })
        assertEquals(before.attempts, after.attempts)
        assertEquals(mapOf("b" to 200L), after.lastOpenAt)
        assertEquals(mapOf("b" to 600L), after.reInterventionAt)
        assertEquals(after, after.withoutApp("a"))
    }
}
