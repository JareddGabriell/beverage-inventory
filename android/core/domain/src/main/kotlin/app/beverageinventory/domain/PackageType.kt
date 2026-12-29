package app.beverageinventory.domain

/**
 * How a supplier sells a product. The names are stored in the database and
 * sent to the server, so they never change. The pt-BR text of each one is in
 * `strings.xml`.
 */
enum class PackageType {
    /** Caixa. */
    BOX,

    /** Fardo. */
    BUNDLE,

    /** Engradado. */
    CRATE,

    /** Unidade: sold one by one. */
    UNIT,
    ;

    /** Whether a package of this type can hold [units]: a single unit is always 1, any other at least 1. */
    fun holds(units: Int): Boolean = if (this == UNIT) units == 1 else units >= 1

    companion object {
        /** The type of a product from before the types (#118), the same as in the server's V7. */
        fun defaultFor(unitsPerPackage: Int): PackageType = if (unitsPerPackage == 1) UNIT else BOX
    }
}
