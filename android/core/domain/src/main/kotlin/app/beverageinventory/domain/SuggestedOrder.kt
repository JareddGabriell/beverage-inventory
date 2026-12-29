package app.beverageinventory.domain

import java.util.UUID

/** A supplier, as the suggested order sees it. [whatsapp] is the number as typed, or null. */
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

    /** Whether a count of [units] raises the alert and enters the suggested order: at the minimum or below it. */
    fun isLow(units: Int): Boolean = units <= minimum
}

/** A product of a supplier. A product without [stockLevels] never enters a suggested order. */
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

/**
 * One line of an order: [packages] whole packages of [product], which was
 * counted at [countedUnits]. An item has at least one package.
 */
data class OrderItem(val product: Product, val countedUnits: Int, val packages: Int)

/** The items to order from one supplier. */
data class SupplierOrder(val supplier: Supplier, val items: List<OrderItem>)

/** The suggested order, built from the last count of each product. */
object SuggestedOrder {

    /**
     * Returns one [SupplierOrder] per supplier that has an item to order, in the
     * order of [suppliers], each with its items in the order of [products].
     * Deleted suppliers and products, products never counted, products
     * without [StockLevels] and products that need no package are left out.
     *
     * @param lastCountedUnits the units of each product in its latest count, by product id
     */
    fun of(
        suppliers: List<Supplier>,
        products: List<Product>,
        lastCountedUnits: Map<UUID, Int>,
    ): List<SupplierOrder> = suppliers
        .filterNot { it.isDeleted }
        .map { supplier ->
            val items = products
                .filter { it.supplierId == supplier.id && !it.isDeleted }
                .mapNotNull { product -> itemOf(product, lastCountedUnits[product.id]) }
            SupplierOrder(supplier, items)
        }
        .filter { it.items.isNotEmpty() }

    private fun itemOf(product: Product, counted: Int?): OrderItem? {
        val levels = product.stockLevels ?: return null
        if (counted == null || !levels.isLow(counted)) return null
        // counted <= minimum <= target, so the shortfall is never negative.
        val packages = PackageMath.wholePackages(levels.target - counted, product.unitsPerPackage)
        // Zero when counted, minimum and target are equal: the stock is already at the target.
        return if (packages == 0) null else OrderItem(product, counted, packages)
    }
}
