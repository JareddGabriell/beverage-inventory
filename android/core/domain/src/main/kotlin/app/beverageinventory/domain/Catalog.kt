package app.beverageinventory.domain

import java.util.UUID

/** A supplier, as an order sees it. [whatsapp] is the number as typed, or null. */
data class Supplier(
    val id: UUID,
    val name: String,
    val whatsapp: String?,
    val isDeleted: Boolean = false,
)

/**
 * The minimum and target stock of a product, in units. They are set together
 * (`product_stock_pair_check` in V1), so a product has both or neither.
 */
data class StockLevels(val minimum: Int, val target: Int) {
    init {
        require(minimum >= 0) { "minimum must not be negative" }
        require(minimum <= target) { "minimum must not exceed target" }
    }

    /** Whether a count of [units] is at the minimum or below it. */
    fun isLow(units: Int): Boolean = units <= minimum
}

/** A product of a supplier. Nothing reads its [stockLevels] any more: they leave the code in #123. */
data class Product(
    val id: UUID,
    val supplierId: UUID,
    val name: String,
    val packageType: PackageType,
    val unitsPerPackage: Int,
    val stockLevels: StockLevels?,
    val isDeleted: Boolean = false,
) {
    init {
        require(packageType.holds(unitsPerPackage)) { "unitsPerPackage does not fit the package type" }
    }
}
