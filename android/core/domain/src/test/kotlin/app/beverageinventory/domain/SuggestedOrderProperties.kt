package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThanOrEqualTo
import assertk.assertions.isLessThan
import assertk.assertions.isLessThanOrEqualTo
import net.jqwik.api.Arbitraries
import net.jqwik.api.Arbitrary
import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.Provide
import net.jqwik.kotlin.api.combine
import net.jqwik.kotlin.api.orNull
import java.util.UUID

/** Properties of [SuggestedOrder], checked by jqwik on random catalogs and counts. */
class SuggestedOrderProperties {

    /** A catalog with the last count of each product, as [SuggestedOrder.of] takes it. */
    data class Catalog(
        val suppliers: List<Supplier>,
        val products: List<Product>,
        val lastCountedUnits: Map<UUID, Int>,
    ) {
        fun order(): List<SupplierOrder> = SuggestedOrder.of(suppliers, products, lastCountedUnits)
    }

    @Property
    fun `every item orders at least one package, covering the shortfall with less than one to spare`(@ForAll("catalogs") catalog: Catalog) {
        for (item in catalog.order().flatMap { it.items }) {
            val shortfall = item.product.stockLevels!!.target - item.countedUnits
            val capacity = item.packages.toLong() * item.product.unitsPerPackage

            assertThat(item.packages).isGreaterThanOrEqualTo(1)
            assertThat(capacity).isGreaterThanOrEqualTo(shortfall.toLong())
            assertThat(capacity - shortfall).isLessThan(item.product.unitsPerPackage.toLong())
        }
    }

    @Property
    fun `no product counted above its minimum enters the order`(@ForAll("catalogs") catalog: Catalog) {
        for (item in catalog.order().flatMap { it.items }) {
            val counted = catalog.lastCountedUnits.getValue(item.product.id)

            assertThat(item.countedUnits).isEqualTo(counted)
            assertThat(counted).isLessThanOrEqualTo(item.product.stockLevels!!.minimum)
        }
    }

    @Property
    fun `grouping keeps every item once, under its own supplier`(@ForAll("catalogs") catalog: Catalog) {
        val orders = catalog.order()
        val liveSuppliers = catalog.suppliers.filterNot { it.isDeleted }.map { it.id }.toSet()
        val expected = catalog.products.filter { product ->
            val counted = catalog.lastCountedUnits[product.id]
            val levels = product.stockLevels
            !product.isDeleted && product.supplierId in liveSuppliers &&
                levels != null && counted != null && counted <= levels.minimum && counted < levels.target
        }

        assertThat(orders.flatMap { order -> order.items.map { it.product } })
            .containsExactlyInAnyOrder(*expected.toTypedArray())
        for (order in orders) {
            assertThat(order.items.map { it.product.supplierId }.toSet()).isEqualTo(setOf(order.supplier.id))
        }
        assertThat(orders.map { it.supplier.id }.distinct().size).isEqualTo(orders.size)
    }

    @Provide
    fun catalogs(): Arbitrary<Catalog> {
        val suppliers = Arbitraries.of(false, true).list().ofMinSize(1).ofMaxSize(4).map { deleted ->
            deleted.mapIndexed { index, isDeleted ->
                Supplier(id = UUID(0, index.toLong()), name = "Fornecedor $index", whatsapp = null, isDeleted = isDeleted)
            }
        }
        return combine(suppliers, productSpecs().list().ofMaxSize(20)) { supplierList, specs ->
            val products = specs.mapIndexed { index, spec ->
                // One index past the suppliers stands for a supplier that is not given.
                val supplierId = supplierList.getOrNull(spec.supplier % (supplierList.size + 1))?.id ?: UUID(9, 9)
                Product(
                    id = UUID(1, index.toLong()),
                    supplierId = supplierId,
                    name = "Produto $index",
                    packageType = PackageType.BOX,
                    unitsPerPackage = spec.unitsPerPackage,
                    stockLevels = spec.minimum?.let { StockLevels(minimum = it, target = it + spec.aboveMinimum) },
                    isDeleted = spec.isDeleted,
                )
            }
            val counts = products.zip(specs).mapNotNull { (product, spec) -> spec.counted?.let { product.id to it } }
            Catalog(supplierList, products, counts.toMap())
        }
    }

    data class ProductSpec(
        val supplier: Int,
        val unitsPerPackage: Int,
        val minimum: Int?,
        val aboveMinimum: Int,
        val counted: Int?,
        val isDeleted: Boolean,
    )

    private fun productSpecs(): Arbitrary<ProductSpec> = combine(
        Arbitraries.integers().between(0, 4),
        Arbitraries.integers().between(1, 48),
        Arbitraries.integers().between(0, 500).orNull(0.2),
        Arbitraries.integers().between(0, 500),
        Arbitraries.integers().between(0, 1000).orNull(0.2),
        Arbitraries.of(false, true),
    ) { supplier, unitsPerPackage, minimum, aboveMinimum, counted, isDeleted ->
        ProductSpec(supplier, unitsPerPackage, minimum, aboveMinimum, counted, isDeleted)
    }
}
