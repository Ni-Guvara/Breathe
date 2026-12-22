package app.opal.feature.stats

import app.opal.core.design.formatDuration
import app.opal.core.model.AnalyticsSnapshot
import app.opal.core.model.AnalyticsTotals
import app.opal.core.model.DayPoint
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

// A session can start before the window and still contribute time within it.
internal val AnalyticsTotals.hasRecords: Boolean
    get() = pauses > 0 || opens > 0 || screenMs > 0L

internal val AnalyticsTotals.unresolved: Int
    get() = pauses - declined - continued

internal val AnalyticsSnapshot.averageDuration: String
    get() = if (totals.opens == 0) "—" else formatDuration(avgDwellMs)

// Accept only aggregates: the preview and the Android share sheet use this exact same text.
internal fun AnalyticsTotals.shareSummary(): String? {
    if (!hasRecords) return null
    return buildString {
        appendLine("breathe · 近 $days 天")
        appendLine("暂停 $pauses 次")
        appendLine("主动放弃 $declined 次")
        appendLine("继续进入 $continued 次")
        if (unresolved > 0) appendLine("未选择或无结果记录 $unresolved 次")
        appendLine("受管应用使用时长 ${formatDuration(screenMs)}")
        append("预计节省 ${formatDuration(savedMs)}")
    }
}

private val fullDate = DateTimeFormatter.ofPattern("yyyy.M.d")
private val shortDate = DateTimeFormatter.ofPattern("M.d")

internal fun dateRange(first: LocalDate, last: LocalDate): String {
    if (first == last) return first.format(fullDate)
    return first.format(fullDate) + " – " + last.format(if (first.year == last.year) shortDate else fullDate)
}

internal data class TrendPoint(val first: LocalDate, val last: LocalDate, val durationMs: Long)

internal fun List<DayPoint>.trendPoints(): List<TrendPoint> {
    if (size <= 30) return map { TrendPoint(it.date, it.date, it.screenMs) }
    return groupBy { YearMonth.from(it.date) }.values.map { days ->
        TrendPoint(days.first().date, days.last().date, days.sumOf { it.screenMs })
    }
}
