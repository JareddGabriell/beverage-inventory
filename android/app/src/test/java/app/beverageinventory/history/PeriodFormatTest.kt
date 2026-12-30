package app.beverageinventory.history

import assertk.assertThat
import assertk.assertions.isEqualTo
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import org.junit.Test

/** The start and the end of a report, on the clock of a phone in São Paulo, 3 hours behind UTC (#135). */
class PeriodFormatTest {

    private val format = PeriodFormat(Clock.system(ZoneId.of("America/Sao_Paulo")))

    /** In UTC it ends on the next day, which is not what the phone shows. */
    @Test
    fun anEndOnTheDayOfTheStartIsOnlyItsTime() {
        val period = format.of(Instant.parse("2026-03-14T23:30:00Z"), Instant.parse("2026-03-15T00:10:00Z"))

        assertThat(period).isEqualTo(Period(start = "14/03/2026 20:30", end = "21:10"))
    }

    @Test
    fun anEndOnAnotherDayHasItsDay() {
        val period = format.of(Instant.parse("2026-03-15T02:50:00Z"), Instant.parse("2026-03-15T03:10:00Z"))

        assertThat(period).isEqualTo(Period(start = "14/03/2026 23:50", end = "15/03/2026 00:10"))
    }

    @Test
    fun aCountFromBeforeTheReportsHasOnlyItsEnd() {
        assertThat(format.of(null, Instant.parse("2026-03-14T12:00:00Z")))
            .isEqualTo(Period(start = null, end = "14/03/2026 09:00"))
    }
}
