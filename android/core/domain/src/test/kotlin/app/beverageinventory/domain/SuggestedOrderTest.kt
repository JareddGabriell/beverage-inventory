package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import org.junit.jupiter.api.Test
import java.util.UUID

class SuggestedOrderTest {

    private val supplier = Supplier(id = UUID.randomUUID(), name = "Distribuidora Exemplo", whatsapp = null)

    private fun product(
        name: String = "Agua sem gas 500 ml",
        unitsPerPackage: Int = 12,
        minimum: Int = 10,
        target: Int = 30,
        supplierId: UUID = supplier.id,
        isDeleted: Boolean = false,
    ) = Product(
        id = UUID.randomUUID(),
        supplierId = supplierId,
        name = name,
        packageType = PackageType.BOX,
        unitsPerPackage = unitsPerPackage,
        stockLevels = StockLevels(minimum = minimum, target = target),
        isDeleted = isDeleted,
    )

    private fun orderedProducts(
        products: List<Product>,
        lastCountedUnits: Map<UUID, Int>,
        suppliers: List<Supplier> = listOf(supplier),
    ): List<Product> =
        SuggestedOrder.of(suppliers, products, lastCountedUnits).flatMap { order -> order.items.map { it.product } }

    @Test
    fun `a product counted at its minimum enters the order`() {
        val water = product(minimum = 10)

        assertThat(orderedProducts(listOf(water), mapOf(water.id to 10))).containsExactly(water)
    }

    @Test
    fun `a product counted below its minimum enters the order`() {
        val water = product(minimum = 10)

        assertThat(orderedProducts(listOf(water), mapOf(water.id to 0))).containsExactly(water)
    }

    @Test
    fun `a product counted above its minimum is left out`() {
        val water = product(minimum = 10)

        assertThat(orderedProducts(listOf(water), mapOf(water.id to 11))).isEmpty()
    }

    @Test
    fun `a product that needs no package is left out`() {
        // Counted at a minimum equal to the target: the stock is already where it should be.
        val water = product(minimum = 24, target = 24)

        assertThat(orderedProducts(listOf(water), mapOf(water.id to 24))).isEmpty()
    }

    @Test
    fun `a product never counted is left out`() {
        val water = product()

        assertThat(orderedProducts(listOf(water), emptyMap())).isEmpty()
    }

    @Test
    fun `a product without minimum and target is left out`() {
        val water = product().copy(stockLevels = null)

        assertThat(orderedProducts(listOf(water), mapOf(water.id to 0))).isEmpty()
    }

    @Test
    fun `a deleted product is left out`() {
        val water = product(isDeleted = true)

        assertThat(orderedProducts(listOf(water), mapOf(water.id to 0))).isEmpty()
    }

    @Test
    fun `the products of a deleted supplier are left out`() {
        val water = product()

        val ordered = orderedProducts(listOf(water), mapOf(water.id to 0), listOf(supplier.copy(isDeleted = true)))

        assertThat(ordered).isEmpty()
    }

    @Test
    fun `the shortfall is rounded up to whole packages`() {
        val water = product(unitsPerPackage = 12, minimum = 10, target = 30)

        val order = SuggestedOrder.of(listOf(supplier), listOf(water), mapOf(water.id to 5))

        // 30 - 5 = 25 units: two packages hold 24, so three.
        assertThat(order.single().items).containsExactly(OrderItem(water, countedUnits = 5, packages = 3))
    }

    @Test
    fun `a shortfall of whole packages orders exactly those packages`() {
        val water = product(unitsPerPackage = 12, minimum = 10, target = 30)

        val order = SuggestedOrder.of(listOf(supplier), listOf(water), mapOf(water.id to 6))

        assertThat(order.single().items).containsExactly(OrderItem(water, countedUnits = 6, packages = 2))
    }

    @Test
    fun `items are grouped by supplier`() {
        val other = Supplier(id = UUID.randomUUID(), name = "Bebidas Ficticias", whatsapp = "5511900000000")
        val water = product(name = "Agua sem gas 500 ml")
        val soda = product(name = "Refrigerante lata", supplierId = other.id)
        val juice = product(name = "Suco de uva 1 l")

        val orders = SuggestedOrder.of(
            listOf(supplier, other),
            listOf(water, soda, juice),
            mapOf(water.id to 0, soda.id to 0, juice.id to 0),
        )

        assertThat(orders.map { order -> order.supplier to order.items.map { it.product } })
            .containsExactly(supplier to listOf(water, juice), other to listOf(soda))
    }

    @Test
    fun `a product of a supplier that is not given is left out`() {
        val water = product(supplierId = UUID.randomUUID())

        assertThat(orderedProducts(listOf(water), mapOf(water.id to 0))).isEmpty()
    }

    @Test
    fun `a supplier with nothing to order gets no order`() {
        val water = product(minimum = 10)

        assertThat(SuggestedOrder.of(listOf(supplier), listOf(water), mapOf(water.id to 20))).isEmpty()
    }
}
