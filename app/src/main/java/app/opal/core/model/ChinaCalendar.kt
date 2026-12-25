package app.opal.core.model

import java.time.DayOfWeek
import java.time.LocalDate

/** Mainland China State Council holiday breaks, including linked days off and weekend shifts. */
internal object ChinaCalendar {
    // MMDD ranges are inclusive. Compare only valid dates so ranges can cross a month boundary.
    private class Schedule(val holidays: List<IntRange>, val shifts: Set<Int>)
    private val schedules = mapOf(
        // https://app.www.gov.cn/govdata/gov/202310/25/508678/article.html
        2024 to Schedule(
            holidays = listOf(101..101, 210..217, 404..406, 501..505, 608..610, 915..917, 1001..1007),
            shifts = setOf(204, 218, 407, 428, 511, 914, 929, 1012)
        ),
        // https://www.forestry.gov.cn/c/www/szxx/594663.jhtml
        2025 to Schedule(
            holidays = listOf(101..101, 128..204, 404..406, 501..505, 531..602, 1001..1008),
            shifts = setOf(126, 208, 427, 928, 1011)
        ),
        // https://www.beijing.gov.cn/zhengce/zhengcefagui/202511/t20251104_4258873.html
        2026 to Schedule(
            holidays = listOf(101..103, 215..223, 404..406, 501..505, 619..621, 925..927, 1001..1007),
            shifts = setOf(104, 214, 228, 509, 920, 1010)
        ),
        // https://chinajob.mohrss.gov.cn/h5/c/2026-11-09/635850.shtml
        2027 to Schedule(
            holidays = listOf(101..103, 205..213, 403..405, 501..505, 609..609, 915..915, 1001..1007),
            shifts = setOf(131, 214, 508, 926, 1009)
        )
    )

    val lastYear: Int = schedules.keys.max()
    fun isCovered(year: Int): Boolean = year in schedules

    private val LocalDate.mmdd get() = monthValue * 100 + dayOfMonth

    fun isHoliday(date: LocalDate): Boolean {
        val days = schedules[date.year] ?: return false
        val key = date.mmdd
        return days.holidays.any { key in it }
    }

    fun isWorkday(date: LocalDate): Boolean {
        val days = schedules[date.year] ?: return false
        val key = date.mmdd
        return if (date.dayOfWeek >= DayOfWeek.SATURDAY) key in days.shifts
        else days.holidays.none { key in it }
    }
}
