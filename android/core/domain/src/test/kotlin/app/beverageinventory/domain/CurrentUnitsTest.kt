package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Test

/** The current units of a product in a count (#133). */
class CurrentUnitsTest {

    private val noon = Instant.parse("2026-12-30T12:00:00Z")

    @Test
    fun `without an edit they are the counted ones`() {
        assertThat(CurrentUnits.of(7, emptyList())).isEqualTo(7)
    }

    @Test
    fun `the newest edit wins in whatever order they arrived`() {
        val older = edit(units = 9, at = noon)
        val newer = edit(units = 0, at = noon.plusMillis(1))

        assertThat(CurrentUnits.of(7, listOf(newer, older))).isEqualTo(0)
        assertThat(CurrentUnits.of(7, listOf(older, newer))).isEqualTo(0)
    }

    /**
     * Two phones can edit in the same millisecond. The second id starts with
     * an 8, which makes it the smaller one for UUID.compareTo: that one
     * compares signed numbers, and SQLite and PostgreSQL do not.
     */
    @Test
    fun `of two edits made at the same time the one with the greater id wins`() {
        val smaller = edit(units = 1, at = noon, id = "7fffffff-0000-4000-8000-000000000000")
        val greater = edit(units = 2, at = noon, id = "80000000-0000-4000-8000-000000000000")

        assertThat(CurrentUnits.of(7, listOf(smaller, greater))).isEqualTo(2)
        assertThat(CurrentUnits.of(7, listOf(greater, smaller))).isEqualTo(2)
    }

    @Test
    fun `an edit that the server refused does not count`() {
        val accepted = edit(units = 9, at = noon)
        val refused = edit(units = 1, at = noon.plusSeconds(60)).copy(refused = true)

        assertThat(CurrentUnits.of(7, listOf(accepted, refused))).isEqualTo(9)
        assertThat(CurrentUnits.of(7, listOf(refused))).isEqualTo(7)
    }

    @Test
    fun `a product added by an edit has units, and none when the server refused it`() {
        val added = edit(units = 4, at = noon)

        assertThat(CurrentUnits.of(null, listOf(added))).isEqualTo(4)
        assertThat(CurrentUnits.of(null, listOf(added.copy(refused = true)))).isNull()
    }

    private fun edit(units: Int, at: Instant, id: String = UUID.randomUUID().toString()) =
        UnitsEdit(UUID.fromString(id), units, at)
}
