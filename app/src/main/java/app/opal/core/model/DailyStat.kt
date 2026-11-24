package app.opal.core.model

import java.time.LocalDate

/**
 * One row per app per day. Everything the stats screen and the AI layer need is computed
 * from this table locally — raw attempt rows never leave the device.
 */
data class DailyStat(
    val date: LocalDate,
    val pkg: String,
    /** Every open of the app, including impulses and opens that were dismissed at the pause. */
    val opens: Int,
    /** Minutes actually spent inside the app (valid opens). */
    val minutes: Long,
    /** Opens that ended within the valid-open threshold — the "muscle memory" opens. */
    val impulseOpens: Int,
    /** Pause screens where the user chose “我不想进入”. */
    val dismissedAtPause: Int,
    /** Pauses shown a second time after the user picked a 1–5 min window. */
    val reIntervened: Int,
    /** Minute of day of the first open, -1 when the app was not opened. */
    val firstOpenMinute: Int,
    /** Opens per hour of day, 24 buckets. */
    val hourHistogram: List<Int>
) {
    val impulseRate: Float
        get() = if (opens == 0) 0f else impulseOpens.toFloat() / opens

    val avgDwellMs: Long
        get() = if (opens == 0) 0L else minutes * 60_000L / opens
}

/** Cross-app metrics used by the stats cards. */
object BehaviorMetrics {

    /** Share of opens that were closed almost immediately. */
    fun impulseRate(stats: List<DailyStat>): Float {
        val opens = stats.sumOf { it.opens }
        if (opens == 0) return 0f
        return stats.sumOf { it.impulseOpens }.toFloat() / opens
    }

    /** Average time spent per open, in ms. */
    fun avgDwellMs(stats: List<DailyStat>): Long {
        val opens = stats.sumOf { it.opens }
        if (opens == 0) return 0L
        return stats.sumOf { it.minutes } * 60_000L / opens
    }

    /** How concentrated usage is: share of opens in the busiest three hours (0..1). */
    fun concentration(stats: List<DailyStat>): Float {
        val hours = sumHours(stats)
        val total = hours.sum()
        if (total == 0) return 0f
        return hours.sortedDescending().take(3).sum().toFloat() / total
    }

    /** Busiest hour of the day, -1 when there is no data. */
    fun peakHour(stats: List<DailyStat>): Int {
        val hours = sumHours(stats)
        val max = hours.maxOrNull() ?: 0
        return if (max == 0) -1 else hours.indexOf(max)
    }

    fun sumHours(stats: List<DailyStat>): List<Int> {
        val out = MutableList(24) { 0 }
        stats.forEach { stat ->
            stat.hourHistogram.forEachIndexed { hour, count ->
                if (hour in 0..23) out[hour] += count
            }
        }
        return out
    }

    /** Busiest three hours, cheapest way to describe “when you lose time”. */
    fun peakWindow(stats: List<DailyStat>): String {
        val hours = sumHours(stats)
        if (hours.sum() == 0) return "还没有足够的数据"
        val top = hours.indices.sortedByDescending { hours[it] }.take(3).sorted()
        return top.joinToString("、") { "${it}点" }
    }
}
