package app.opal.core.policy

import app.opal.core.model.BlockKind
import app.opal.core.model.Decision
import app.opal.core.model.DecisionReason
import app.opal.core.model.FrictionMode
import app.opal.core.model.ManagedApp
import app.opal.core.model.OpenOutcome
import app.opal.core.model.ScheduleWindow
import app.opal.core.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class PolicyTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    private fun app(
        pkg: String = "com.example.app",
        cooldown: Int = 300,
        grace: Int = 60,
        limit: Int? = null,
        friction: FrictionMode = FrictionMode.WAIT_10S
    ) = ManagedApp(
        packageName = pkg,
        label = "Example",
        cooldownSeconds = cooldown,
        graceSeconds = grace,
        dailyLimit = limit,
        friction = friction
    )

    private fun snapshot(
        now: Long,
        apps: List<ManagedApp> = listOf(app()),
        schedules: List<ScheduleWindow> = emptyList(),
        used: Map<String, Int> = emptyMap(),
        last: Map<String, Long> = emptyMap(),
        settings: UserSettings = UserSettings()
    ) = PolicySnapshot(
        apps = apps.associateBy { it.packageName },
        schedules = schedules,
        dailyUsed = used,
        lastValidOpenAt = last,
        now = now,
        settings = settings,
        zone = zone
    )

    // ---- schedule ----

    @Test
    fun `window covering now is found`() {
        val w = ScheduleWindow(1, startMinute = 23 * 60, endMinute = 6 * 60)
        val found = ScheduleEvaluator.activeWindow(listOf(w), "pkg", millis(2026, 11, 20, 2, 0), zone)
        assertEquals(w, found)
    }

    @Test
    fun `cross-midnight window uses yesterday mask after midnight`() {
        // Monday 23:00 -> 06:00, checked Tuesday 02:00
        val mondayOnly = ScheduleWindow(1, daysMask = 1 shl 0, startMinute = 23 * 60, endMinute = 6 * 60)
        val tuesday = LocalDate.of(2026, 11, 17) // 2026-11-17 is a Tuesday
        val at = tuesday.atTime(2, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(mondayOnly, ScheduleEvaluator.activeWindow(listOf(mondayOnly), "pkg", at, zone))
    }

    @Test
    fun `window does not fire outside range`() {
        val w = ScheduleWindow(1, startMinute = 9 * 60, endMinute = 18 * 60)
        val found = ScheduleEvaluator.activeWindow(listOf(w), "pkg", millis(2026, 11, 20, 20, 0), zone)
        assertEquals(null, found)
    }

    // ---- policy ----

    @Test
    fun `unmanaged package is allowed`() {
        val d = PolicyEngine().evaluate("com.other", snapshot(millis(2026, 11, 20, 10, 0)))
        assertTrue(d is Decision.Allow && d.reason == DecisionReason.NOT_RESTRICTED)
    }

    @Test
    fun `schedule beats budget and cooldown`() {
        val now = millis(2026, 11, 20, 2, 0)
        val w = ScheduleWindow(1, startMinute = 0, endMinute = 23 * 60)
        val d = PolicyEngine().evaluate(
            "com.example.app",
            snapshot(now, schedules = listOf(w), used = mapOf("com.example.app" to 99),
                settings = UserSettings())
        )
        assertTrue(d is Decision.Block && d.kind == BlockKind.RECURRING_BLOCK)
    }

    @Test
    fun `budget exhaustion hard blocks`() {
        val d = PolicyEngine().evaluate(
            "com.example.app",
            snapshot(millis(2026, 11, 20, 12, 0), apps = listOf(app(limit = 2)), used = mapOf("com.example.app" to 2))
        )
        assertTrue(d is Decision.Block && d.kind == BlockKind.DAILY_BUDGET)
    }

    @Test
    fun `cooldown keeps the app quiet instead of blocking`() {
        val now = millis(2026, 11, 20, 12, 0)
        val d = PolicyEngine().evaluate(
            "com.example.app",
            snapshot(now, last = mapOf("com.example.app" to now - 60_000))
        )
        assertTrue(d is Decision.Allow && d.reason == DecisionReason.WITHIN_GRACE_WINDOW)
    }

    @Test
    fun `grace window allows silently`() {
        val now = millis(2026, 11, 20, 12, 0)
        val d = PolicyEngine().evaluate(
            "com.example.app",
            snapshot(now, apps = listOf(app(cooldown = 30, grace = 60)), last = mapOf("com.example.app" to now - 30_000))
        )
        assertTrue(d is Decision.Allow && d.reason == DecisionReason.WITHIN_GRACE_WINDOW)
    }

    @Test
    fun `normal open intervenes with the friction wait`() {
        val now = millis(2026, 11, 20, 12, 0)
        val d = PolicyEngine().evaluate(
            "com.example.app",
            snapshot(now, apps = listOf(app(friction = FrictionMode.BREATHING)))
        )
        assertTrue(d is Decision.Intervene && d.kind == BlockKind.INTERVENTION && d.durationMs == 10_000)
    }

    // ---- session accounting ----

    @Test
    fun `five second rule`() {
        assertEquals(OpenOutcome.IMPULSE, SessionAccounting.classify(4_999, true, 5_000))
        assertEquals(OpenOutcome.VALID, SessionAccounting.classify(5_000, true, 5_000))
        assertEquals(OpenOutcome.IMPULSE, SessionAccounting.classify(30_000, false, 5_000))
    }
}
