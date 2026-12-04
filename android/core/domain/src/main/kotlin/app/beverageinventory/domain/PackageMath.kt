package app.beverageinventory.domain

/**
 * Package arithmetic for stock and orders. Pure Kotlin, so it is unit-tested,
 * property-tested and mutation-tested without Android.
 */
object PackageMath {

    /**
     * Returns the smallest number of whole packages that holds at least [units] units.
     *
     * @throws IllegalArgumentException if [units] is negative or [unitsPerPackage] is below one
     */
    fun wholePackages(units: Int, unitsPerPackage: Int): Int {
        require(units >= 0) { "units must not be negative" }
        require(unitsPerPackage >= 1) { "unitsPerPackage must be at least 1" }
        // Not units + unitsPerPackage - 1, which overflows near Int.MAX_VALUE.
        val full = units / unitsPerPackage
        return if (units % unitsPerPackage == 0) full else full + 1
    }
}
