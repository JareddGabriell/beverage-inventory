package app.beverageinventory.domain

/** The units typed for a product in a count, once read. */
sealed interface TypedUnits {
    /** Nothing typed: the product is not part of the count. Zero is a count, and this is not. */
    data object Empty : TypedUnits

    data class Counted(val units: Int) : TypedUnits

    /** Not a whole number from 0. */
    data object Refused : TypedUnits
}

/** The rules of a stock count. It is always in units, never in packages. */
object CountRules {

    /** Reads the units as typed. */
    fun unitsOf(typed: String): TypedUnits {
        if (typed.isBlank()) return TypedUnits.Empty
        return wholeNumber(typed)?.let(TypedUnits::Counted) ?: TypedUnits.Refused
    }

    /**
     * The typed units with one more package, or null when what is typed cannot
     * be read or the sum does not fit in an Int. An empty field counts as zero.
     */
    fun plusPackage(typed: String, unitsPerPackage: Int): Int? {
        val units = when (val read = unitsOf(typed)) {
            TypedUnits.Empty -> 0
            is TypedUnits.Counted -> read.units
            TypedUnits.Refused -> return null
        }
        return if (units > Int.MAX_VALUE - unitsPerPackage) null else units + unitsPerPackage
    }
}
