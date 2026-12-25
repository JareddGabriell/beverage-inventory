package app.beverageinventory.domain

/** What is wrong with a number typed for a product. */
enum class ProductProblem {
    /** Not a whole number from 1. */
    UnitsPerPackageInvalid,

    /** Not a whole number from 0. */
    MinimumInvalid,

    /** Not a whole number from 0. */
    TargetInvalid,

    /** Left out, with a target typed. */
    MinimumMissing,

    /** Left out, with a minimum typed. */
    TargetMissing,

    MinimumAboveTarget,
}

/** The numbers of a product as they were typed, once checked. */
sealed interface ProductNumbers {
    data class Valid(val unitsPerPackage: Int, val stockLevels: StockLevels?) : ProductNumbers

    /** Every problem found, at least one. */
    data class Refused(val problems: Set<ProductProblem>) : ProductNumbers
}

/** The rules of a product's fields that the app checks before it saves one. */
object ProductRules {

    // LANDMINE: [0-9] and not toIntOrNull alone, which also takes a sign and the digits of other scripts.
    private val WHOLE_NUMBER = Regex("[0-9]+")

    /** Reads the fields as typed. [minimum] and [target] are left blank together, or not at all. */
    fun numbersOf(unitsPerPackage: String, minimum: String, target: String): ProductNumbers {
        val units = wholeNumber(unitsPerPackage)?.takeIf { it >= 1 }
        val lowest = wholeNumber(minimum)
        val wanted = wholeNumber(target)
        val withoutLevels = minimum.isBlank() && target.isBlank()
        val problems = buildSet {
            if (units == null) add(ProductProblem.UnitsPerPackageInvalid)
            if (!withoutLevels) {
                if (minimum.isBlank()) add(ProductProblem.MinimumMissing) else if (lowest == null) add(ProductProblem.MinimumInvalid)
                if (target.isBlank()) add(ProductProblem.TargetMissing) else if (wanted == null) add(ProductProblem.TargetInvalid)
                if (lowest != null && wanted != null && lowest > wanted) add(ProductProblem.MinimumAboveTarget)
            }
        }
        if (problems.isNotEmpty()) return ProductNumbers.Refused(problems)
        // Without a problem, every number that was typed was read.
        return ProductNumbers.Valid(units!!, if (withoutLevels) null else StockLevels(lowest!!, wanted!!))
    }

    /** Null for anything else, a number too long for an Int included. */
    private fun wholeNumber(typed: String): Int? = typed.trim().takeIf(WHOLE_NUMBER::matches)?.toIntOrNull()
}
