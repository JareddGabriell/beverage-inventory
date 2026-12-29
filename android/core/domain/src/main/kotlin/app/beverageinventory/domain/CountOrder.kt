package app.beverageinventory.domain

import java.util.UUID

/**
 * One line of an order: [packages] whole packages of [product], which was
 * counted at [countedUnits]. An item has at least one package.
 */
data class OrderItem(val product: Product, val countedUnits: Int, val packages: Int) {
    init {
        require(packages >= 1) { "an item needs at least one package" }
    }
}

/** The items to order from one supplier. */
data class SupplierOrder(val supplier: Supplier, val items: List<OrderItem>)

/** The order the manager builds from one count (#118). Nothing is suggested: the manager types the packages. */
object CountOrder {

    /** Reads the packages as typed: none for an empty field, and null for what is not a whole number from 0. */
    fun packagesOf(typed: String): Int? = if (typed.isBlank()) 0 else wholeNumber(typed)

    /**
     * Returns one [SupplierOrder] per supplier that has a product to order,
     * in the order of [suppliers], each with its items in the order of
     * [products]. Only what was counted can be ordered. Deleted suppliers and
     * products, and products without packages, are left out.
     *
     * @param countedUnits the units of each product of the count, by product id
     * @param packages the packages typed for each product, by product id
     * @throws IllegalArgumentException if a value of [packages] is negative
     */
    fun of(
        suppliers: List<Supplier>,
        products: List<Product>,
        countedUnits: Map<UUID, Int>,
        packages: Map<UUID, Int>,
    ): List<SupplierOrder> {
        require(packages.values.all { it >= 0 }) { "packages must not be negative" }
        return suppliers
            .filterNot { it.isDeleted }
            .map { supplier ->
                val items = products
                    .filter { it.supplierId == supplier.id && !it.isDeleted }
                    .mapNotNull { product -> itemOf(product, countedUnits[product.id], packages[product.id] ?: 0) }
                SupplierOrder(supplier, items)
            }
            .filter { it.items.isNotEmpty() }
    }

    private fun itemOf(product: Product, counted: Int?, packages: Int): OrderItem? =
        if (counted == null || packages == 0) null else OrderItem(product, counted, packages)
}
