package app.opal.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Aggregated numbers for one period (7 / 30 / 365 days). Kept serialisable for the AI layer. */
data class AnalyticsTotals(
    val days: Int,
    /** Estimated time not spent because pauses were declined. */
    val savedMs: Long,
    val screenMs: Long,
    val opens: Int,
    val pauses: Int,
    val impulses: Int,
    val declined: Int,
    val continued: Int
)

data class DayPoint(
    val date: LocalDate,
    val screenMs: Long,
    val opens: Int,
    val pauses: Int
)

data class AppSummary(
    val pkg: String,
    val opens: Int,
    val screenMs: Long,
    val pauses: Int,
    val impulses: Int,
    val avgDwellMs: Long
) {
    val impulseRate: Float
        get() = if (opens == 0) 0f else impulses.toFloat() / opens
}

data class AnalyticsSnapshot(
    val totals: AnalyticsTotals,
    val daily: List<DayPoint>,
    val hours: List<Int>,
    val apps: List<AppSummary>
) {
    val impulseRate: Float
        get() = if (totals.opens == 0) 0f else totals.impulses.toFloat() / totals.opens

    val avgDwellMs: Long
        get() = if (totals.opens == 0) 0L else apps.sumOf { it.avgDwellMs * it.opens } / totals.opens

    /** Share of opens in the busiest three hours. */
    val concentration: Float
        get() {
            val total = hours.sum()
            if (total == 0) return 0f
            return hours.sortedDescending().take(3).sum().toFloat() / total
        }
}

/** Aggregate confirmed pauses and actual foreground sessions on the same calendar timeline. */
fun aggregateUsage(
    attempts: List<OpenAttempt>,
    days: Int,
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone)
): AnalyticsSnapshot {
    require(days > 0)
    val from = today.minusDays(days.toLong() - 1)
    val boundaries = LongArray(days + 1) { from.plusDays(it.toLong()).atStartOfDay(zone).toInstant().toEpochMilli() }
    val screenByDay = LongArray(days)
    val opensByDay = IntArray(days)
    val pausesByDay = IntArray(days)
    val hours = IntArray(24)
    data class Usage(var screen: Long = 0, var opens: Int = 0, var pauses: Int = 0,
                     var impulses: Int = 0, var declined: Int = 0, var openedDuration: Long = 0)
    var continued = 0
    val byApp = mutableMapOf<String, Usage>()
    attempts.forEach { record ->
        val start = record.startedAt
        val end = start + record.durationMs.coerceAtLeast(0)
        if (start >= boundaries.last() || (start < boundaries.first() && end <= boundaries.first())) return@forEach
        val local = if (start >= boundaries.first()) Instant.ofEpochMilli(start).atZone(zone) else null
        val day = local?.let { (it.toLocalDate().toEpochDay() - from.toEpochDay()).toInt() }
        val app = byApp.getOrPut(record.packageName) { Usage() }
        if (record.blockKind != null) {
            if (day != null) {
                pausesByDay[day]++
                app.pauses++
                // Legacy id=0 rows counted all attempted launches as declined; their choice is unknown.
                if (record.id != 0L) {
                    when (record.outcome) {
                        OpenOutcome.DISMISSED -> app.declined++
                        OpenOutcome.CONTINUED -> continued++
                        else -> Unit
                    }
                }
            }
            return@forEach
        }
        if (day != null) {
            opensByDay[day]++
            hours[requireNotNull(local).hour]++
            app.opens++
            app.openedDuration += record.durationMs.coerceAtLeast(0)
            if (record.outcome == OpenOutcome.IMPULSE) app.impulses++
        }
        var index = day ?: 0
        while (index < days && boundaries[index] < end) {
            val overlap = minOf(end, boundaries[index + 1]) - maxOf(start, boundaries[index])
            screenByDay[index] += overlap
            app.screen += overlap
            index++
        }
    }
    val apps = byApp.map { (pkg, usage) ->
        AppSummary(pkg, usage.opens, usage.screen, usage.pauses, usage.impulses,
            if (usage.opens == 0) 0 else usage.openedDuration / usage.opens)
    }.sortedWith(compareByDescending<AppSummary> { it.screenMs }.thenByDescending { it.pauses }.thenBy { it.pkg })
    return AnalyticsSnapshot(
        totals = AnalyticsTotals(days, apps.sumOf { byApp.getValue(it.pkg).declined * maxOf(it.avgDwellMs, 30_000L) },
            screenByDay.sum(), opensByDay.sum(), pausesByDay.sum(), apps.sumOf { it.impulses },
            declined = byApp.values.sumOf { it.declined }, continued = continued),
        daily = List(days) { DayPoint(from.plusDays(it.toLong()), screenByDay[it], opensByDay[it], pausesByDay[it]) },
        hours = hours.toList(),
        apps = apps
    )
}
