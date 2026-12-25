package app.opal.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class QuietRepeat {
    ONCE, DAILY, WORKDAYS, HOLIDAYS, WEEKDAYS;

    val usesCalendar: Boolean get() = this == WORKDAYS || this == HOLIDAYS
}

/** Wall-clock minutes in the device zone. Only the explicit all-day choice uses 24:00. */
data class QuietPeriod(
    val id: String,
    val startMinute: Int,
    val endMinute: Int,
    val repeat: QuietRepeat,
    val onceDate: LocalDate? = null,
    val enabled: Boolean = true
) {
    init {
        require(id.isNotBlank())
        require(startMinute in 0..1439 && (endMinute in 0..1439 || allDay))
        require(startMinute != endMinute)
        require((repeat == QuietRepeat.ONCE) == (onceDate != null))
        require(onceDate == null || onceDate.year in 1..9999)
    }

    val allDay: Boolean get() = startMinute == 0 && endMinute == 1440
    val overnight: Boolean get() = endMinute < startMinute

    private fun matches(date: LocalDate): Boolean = when (repeat) {
        QuietRepeat.ONCE -> date == onceDate
        QuietRepeat.DAILY -> true
        QuietRepeat.WORKDAYS -> ChinaCalendar.isWorkday(date)
        QuietRepeat.HOLIDAYS -> ChinaCalendar.isHoliday(date)
        QuietRepeat.WEEKDAYS -> date.dayOfWeek.value <= 5
    }

    private fun endOn(startDate: LocalDate, zone: ZoneId): Long {
        val date = if (overnight || allDay) startDate.plusDays(1) else startDate
        return date.atTime(LocalTime.ofSecondOfDay(endMinute % 1440 * 60L))
            .atZone(zone).toInstant().toEpochMilli()
    }

    fun expired(now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        onceDate != null && now >= endOn(onceDate, zone)

    /** A Friday night can extend into Saturday. Always check the starting day's calendar. */
    internal fun activeEnd(now: Long, today: LocalDate, zone: ZoneId): Long? {
        if (!enabled) return null
        fun on(date: LocalDate): Long? {
            if (!matches(date)) return null
            val start = date.atTime(LocalTime.ofSecondOfDay(startMinute * 60L))
                .atZone(zone).toInstant().toEpochMilli()
            if (now < start) return null
            return endOn(date, zone).takeIf { now < it }
        }
        return on(today) ?: if (overnight) on(today.minusDays(1)) else null
    }
}

/** Wake at the latest active end and re-evaluate. Adjacent/overlapping rules never flash a pause. */
fun List<QuietPeriod>.quietUntil(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
    if (isEmpty()) return null
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return maxOfOrNull { it.activeEnd(now, today, zone) ?: Long.MIN_VALUE }?.takeIf { it > now }
}
