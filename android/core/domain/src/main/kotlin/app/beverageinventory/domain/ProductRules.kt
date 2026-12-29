package app.beverageinventory.domain

/** What is wrong with the package of a product. */
enum class ProductProblem {
    /** No type was picked. */
    PackageTypeMissing,

    /** Not a whole number from 1, or not 1 for a single unit. */
    UnitsPerPackageInvalid,
}

/** The package of a product as it was picked and typed, once checked. */
sealed interface ProductPackage {
    data class Valid(val type: PackageType, val units: Int) : ProductPackage

    /** Every problem found, at least one. */
    data class Refused(val problems: Set<ProductProblem>) : ProductPackage
}

/** The rules of a product's fields that the app checks before it saves one. */
object ProductRules {

    /** Reads the [type] picked, null when none was, and the [units] as typed. */
    fun packageOf(type: PackageType?, units: String): ProductPackage {
        // Without a type, the units are still checked, by what every type needs.
        val read = wholeNumber(units)?.takeIf { type?.holds(it) ?: (it >= 1) }
        if (type != null && read != null) return ProductPackage.Valid(type, read)
        return ProductPackage.Refused(
            buildSet {
                if (type == null) add(ProductProblem.PackageTypeMissing)
                if (read == null) add(ProductProblem.UnitsPerPackageInvalid)
            },
        )
    }
}
