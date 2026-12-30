package app.beverageinventory.domain

import java.time.Instant
import java.util.UUID

/** An edit of the units of one product in a count (#133). */
data class UnitsEdit(
    val id: UUID,
    val units: Int,
    val editedAt: Instant,
    /** The server did not accept it, so no other phone has it. */
    val refused: Boolean = false,
)

/** The units of a product in a count after its edits. A count and its edits never change: this reads them together. */
object CurrentUnits {

    /**
     * The units of the newest edit, or the [counted] ones without an edit
     * that counts. Null when there is neither: [counted] is null for a
     * product that only an edit added.
     *
     * LANDMINE: of two edits made at the same time, the greater id wins, so
     * every phone shows the same units. The ids are compared as text, which is
     * the order of SQLite and PostgreSQL. UUID.compareTo has another one: it
     * compares signed numbers.
     */
    fun of(counted: Int?, edits: List<UnitsEdit>): Int? = edits
        .filterNot(UnitsEdit::refused)
        .maxWithOrNull(compareBy(UnitsEdit::editedAt).thenBy { it.id.toString() })
        ?.units ?: counted
}
