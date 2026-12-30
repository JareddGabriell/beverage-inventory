package app.beverageinventory.history

import app.beverageinventory.ui.format.dayAndTime
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The [start] and the [end] of a report as the screens write them. A count from before the reports has no start. */
internal data class Period(val start: String?, val end: String)

/** Writes the period of a report on the phone's [clock]. An end on the day of the start is only its time. */
internal class PeriodFormat(private val clock: Clock) {
    private val dayAndTime = dayAndTime(clock)
    private val time = DateTimeFormatter.ofPattern("HH:mm").withZone(clock.zone)

    fun of(startedAt: Instant?, endedAt: Instant): Period = Period(
        start = startedAt?.let(dayAndTime::format),
        end = (if (startedAt != null && dayOf(startedAt) == dayOf(endedAt)) time else dayAndTime).format(endedAt),
    )

    private fun dayOf(moment: Instant): LocalDate = moment.atZone(clock.zone).toLocalDate()
}
