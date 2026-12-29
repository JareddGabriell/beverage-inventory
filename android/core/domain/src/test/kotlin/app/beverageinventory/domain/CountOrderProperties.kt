package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThanOrEqualTo
import net.jqwik.api.Arbitraries
import net.jqwik.api.Arbitrary
import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.Provide
import net.jqwik.kotlin.api.combine
import net.jqwik.kotlin.api.orNull
import java.util.UUID

/** Properties of [CountOrder], checked by jqwik on random catalogs, counts and typed packages. */
class CountOrderProperties {

    data class Line(val supplier: Int, val counted: Int?, val packages: Int?, val isDeleted: Boolean)

    data class Input(val suppliers: List<Supplier>, val lines: List<Line>) {
        val products = lines.mapIndexed { index, line ->
            Product(
                id = UUID(1, index.toLong()),
                // One index past the suppliers stands for a supplier that is not given.
                supplierId = UUID(0, (line.supplier % (suppliers.size + 1)).toLong()),
                name = "Produto $index",
                packageType = PackageType.BOX,
                unitsPerPackage = 6,
                stockLevels = null,
                isDeleted = line.isDeleted,
            )
        }
        val counted = products.zip(lines).mapNotNull { (product, line) -> line.counted?.let { product.id to it } }.toMap()
        val packages = products.zip(lines).mapNotNull { (product, line) -> line.packages?.let { product.id to it } }.toMap()

        fun orders(): List<SupplierOrder> = CountOrder.of(suppliers, products, counted, packages)
    }

    @Property
    fun `every product that can be ordered is there once, with what was counted and typed`(@ForAll("inputs") input: Input) {
        val live = input.suppliers.filterNot { it.isDeleted }.map { it.id }.toSet()
        val expected = input.products
            .filter { !it.isDeleted && it.supplierId in live && it.id in input.counted && (input.packages[it.id] ?: 0) > 0 }
            .map { OrderItem(it, input.counted.getValue(it.id), input.packages.getValue(it.id)) }

        assertThat(input.orders().flatMap { it.items }).containsExactlyInAnyOrder(*expected.toTypedArray())
    }

    @Property
    fun `every order is of one supplier, which appears once and has something to order`(@ForAll("inputs") input: Input) {
        val orders = input.orders()

        for (order in orders) {
            assertThat(order.items.size).isGreaterThanOrEqualTo(1)
            assertThat(order.items.map { it.product.supplierId }.toSet()).isEqualTo(setOf(order.supplier.id))
        }
        assertThat(orders.map { it.supplier.id }.distinct().size).isEqualTo(orders.size)
    }

    @Provide
    fun inputs(): Arbitrary<Input> {
        val suppliers = Arbitraries.of(false, true).list().ofMaxSize(4).map { deleted ->
            deleted.mapIndexed { index, isDeleted ->
                Supplier(id = UUID(0, index.toLong()), name = "Fornecedor $index", whatsapp = null, isDeleted = isDeleted)
            }
        }
        val lines = combine(
            Arbitraries.integers().between(0, 4),
            Arbitraries.integers().between(0, 1000).orNull(0.2),
            Arbitraries.integers().between(0, 50).orNull(0.3),
            Arbitraries.of(false, false, true),
        ) { supplier, counted, packages, isDeleted -> Line(supplier, counted, packages, isDeleted) }
        return combine(suppliers, lines.list().ofMaxSize(20)) { supplierList, lineList -> Input(supplierList, lineList) }
    }
}
