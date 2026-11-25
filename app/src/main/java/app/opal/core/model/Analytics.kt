package app.opal.core.model

import java.time.LocalDate

/** Aggregated numbers for one period (7 / 30 / 365 days). Kept serialisable for the AI layer. */
data class AnalyticsTotals(
    val days: Int,
    /** Estimated time not spent because pauses were declined. */
    val savedMs: Long,
    val screenMs: Long,
    val opens: Int,
    val pauses: Int,
    val impulses: Int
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
        get() = if (totals.opens == 0) 0L else totals.screenMs / totals.opens

    /** Share of opens in the busiest three hours. */
    val concentration: Float
        get() {
            val total = hours.sum()
            if (total == 0) return 0f
            return hours.sortedDescending().take(3).sum().toFloat() / total
        }
}
