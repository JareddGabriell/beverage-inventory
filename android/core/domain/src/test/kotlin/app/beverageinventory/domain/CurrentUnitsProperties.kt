package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import java.time.Instant
import java.util.UUID
import kotlin.random.Random
import net.jqwik.api.Arbitraries
import net.jqwik.api.Arbitrary
import net.jqwik.api.Combinators
import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.Provide

/** Every phone ends with the same units, whatever it received first (#133). */
class CurrentUnitsProperties {

    @Property
    fun `the order in which the edits arrive does not matter`(
        @ForAll("edits") edits: List<UnitsEdit>,
        @ForAll seed: Long,
    ) {
        assertThat(CurrentUnits.of(COUNTED, edits.shuffled(Random(seed)))).isEqualTo(CurrentUnits.of(COUNTED, edits))
    }

    @Property
    fun `a refused edit is as if it was not there`(@ForAll("edits") edits: List<UnitsEdit>) {
        assertThat(CurrentUnits.of(COUNTED, edits)).isEqualTo(CurrentUnits.of(COUNTED, edits.filterNot(UnitsEdit::refused)))
    }

    @Property
    fun `an edit newer than the others decides`(@ForAll("edits") edits: List<UnitsEdit>, @ForAll units: Int) {
        val newest = UnitsEdit(UUID(0, 0), units, Instant.ofEpochMilli(LAST_MILLI + 1))

        assertThat(CurrentUnits.of(COUNTED, edits + newest)).isEqualTo(units)
    }

    /** Few times, so edits of the same millisecond are common; an id is of one edit only. */
    @Provide
    fun edits(): Arbitrary<List<UnitsEdit>> = Combinators.combine(
        Arbitraries.create { UUID.randomUUID() },
        Arbitraries.integers().between(0, 1000),
        Arbitraries.longs().between(0, LAST_MILLI),
        Arbitraries.of(true, false),
    ).`as` { id, units, at, refused -> UnitsEdit(id, units, Instant.ofEpochMilli(at), refused) }
        .list().ofMaxSize(8).uniqueElements(UnitsEdit::id)

    private companion object {
        const val COUNTED = 7
        const val LAST_MILLI = 3L
    }
}
