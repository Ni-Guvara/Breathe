package app.opal.core.policy

import app.opal.core.model.BlockKind
import app.opal.core.model.Decision
import app.opal.core.model.DecisionReason
import app.opal.core.model.ManagedApp
import app.opal.core.model.OpenOutcome
import app.opal.core.model.QuietPeriod
import app.opal.core.model.quietUntil
import app.opal.core.model.ScheduleWindow
import app.opal.core.model.UserSettings
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Immutable view of everything the policy engine needs. Pure data in, pure decision out —
 * no Android types, no clock access, no database. This is the part that must stay testable.
 */
data class PolicySnapshot(
    val apps: Map<String, ManagedApp>,
    val schedules: List<ScheduleWindow>,
    val dailyUsed: Map<String, Int> = emptyMap(),
    val lastValidOpenAt: Map<String, Long> = emptyMap(),
    val now: Long,
    val settings: UserSettings = UserSettings(),
    val schedulesSuppressed: Boolean = false,
    val zone: ZoneId = ZoneId.systemDefault(),
    val quietPeriods: List<QuietPeriod> = emptyList(),
    val inChannels: Boolean = false
)

object ScheduleEvaluator {

    /** Bit 0 = Monday … bit 6 = Sunday. */
    fun dayBit(day: DayOfWeek): Int = 1 shl (day.value - 1)

    /**
     * Returns the window covering [now] for [packageName], or null.
     * Handles windows that cross midnight (23:00 → 06:00).
     */
    fun activeWindow(
        schedules: List<ScheduleWindow>,
        packageName: String,
        now: Long,
        zone: ZoneId
    ): ScheduleWindow? {
        if (schedules.isEmpty()) return null
        val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        val minute = local.hour * 60 + local.minute
        val todayBit = dayBit(local.dayOfWeek)
        val yesterdayBit = dayBit(local.dayOfWeek.minus(1))

        for (w in schedules) {
            if (!w.enabled) continue
            if (w.packageName != null && w.packageName != packageName) continue

            if (w.startMinute <= w.endMinute) {
                if (todayBit and w.daysMask != 0 && minute in w.startMinute until w.endMinute) return w
            } else {
                // crosses midnight: the tail belongs to yesterday's window
                if (minute >= w.startMinute && todayBit and w.daysMask != 0) return w
                if (minute < w.endMinute && yesterdayBit and w.daysMask != 0) return w
            }
        }
        return null
    }

    /** Epoch millis at which [window] stops covering [now]. */
    fun windowEnd(window: ScheduleWindow, now: Long, zone: ZoneId): Long {
        val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        var end = local.withHour(window.endMinute / 60).withMinute(window.endMinute % 60).withSecond(0).withNano(0)
        if (!end.isAfter(local)) end = end.plusDays(1)
        return end.atZone(zone).toInstant().toEpochMilli()
    }
}

object BudgetEvaluator {
    fun remaining(app: ManagedApp, used: Int): Int =
        if (app.dailyLimit == null) Int.MAX_VALUE else (app.dailyLimit - used).coerceAtLeast(0)
}

/**
 * The decision pipeline. Order matters and mirrors the recovered one sec logic:
 * schedule → budget → cooldown → grace → intervene.
 */
class PolicyEngine {

    fun evaluate(packageName: String, snapshot: PolicySnapshot): Decision {
        val app = snapshot.apps[packageName]
            ?: return Decision.Allow(DecisionReason.NOT_RESTRICTED)
        if (!app.enabled || (app.protectsChannelsOnly && !snapshot.inChannels)) {
            return Decision.Allow(DecisionReason.NOT_RESTRICTED)
        }

        if (snapshot.quietPeriods.quietUntil(snapshot.now, snapshot.zone) != null) {
            return Decision.Allow(DecisionReason.QUIET_PERIOD)
        }

        if (!snapshot.schedulesSuppressed) {
            val window = ScheduleEvaluator.activeWindow(
                snapshot.schedules, packageName, snapshot.now, snapshot.zone
            )
            if (window != null) {
                return Decision.Block(
                    BlockKind.RECURRING_BLOCK,
                    ScheduleEvaluator.windowEnd(window, snapshot.now, snapshot.zone)
                )
            }
        }

        val used = snapshot.dailyUsed[packageName] ?: 0
        if (BudgetEvaluator.remaining(app, used) <= 0) {
            return Decision.Block(BlockKind.DAILY_BUDGET, nextMidnight(snapshot))
        }

        // After the user chooses to enter, the app stays quiet for the cooldown window.
        // A second pause is scheduled explicitly by the service (1–5 min), not by the policy.
        val last = snapshot.lastValidOpenAt[packageName]
        if (last != null) {
            val quietMs = maxOf(app.cooldownSeconds, app.graceSeconds) * 1000L
            if (snapshot.now - last < quietMs) {
                return Decision.Allow(DecisionReason.WITHIN_GRACE_WINDOW)
            }
        }

        val duration = app.interventionMs ?: (app.friction.waitSeconds * 1000)
        return Decision.Intervene(BlockKind.INTERVENTION, duration)
    }

    private fun nextMidnight(snapshot: PolicySnapshot): Long {
        val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(snapshot.now), snapshot.zone)
        return local.toLocalDate().plusDays(1).atStartOfDay(snapshot.zone).toInstant().toEpochMilli()
    }
}

/** Session accounting: what counts as a real open (the 5-second rule). */
object SessionAccounting {
    fun classify(
        durationMs: Long, endedByHome: Boolean, thresholdMs: Long, endedByIntervention: Boolean = false
    ): OpenOutcome = if (durationMs >= thresholdMs && (endedByHome || endedByIntervention)) {
        OpenOutcome.VALID
    } else {
        OpenOutcome.IMPULSE
    }
}
