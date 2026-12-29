package app.beverageinventory.domain

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isInstanceOf
import org.junit.jupiter.api.Test
import java.util.UUID

class CountOrderTest {

    private val supplier = Supplier(id = UUID.randomUUID(), name = "Distribuidora Exemplo", whatsapp = null)
    private val other = Supplier(id = UUID.randomUUID(), name = "Bebidas Ficticias", whatsapp = "5511900000000")

    private fun product(name: String, supplierId: UUID = supplier.id, isDeleted: Boolean = false) = Product(
        id = UUID.randomUUID(),
        supplierId = supplierId,
        name = name,
        packageType = PackageType.BOX,
        unitsPerPackage = 12,
        stockLevels = null,
        isDeleted = isDeleted,
    )

    private val water = product("Agua sem gas 500 ml")
    private val soda = product("Refrigerante lata", supplierId = other.id)
    private val juice = product("Suco de uva 1 l")

    @Test
    fun `the typed packages are grouped by supplier, with the counted units`() {
        val orders = CountOrder.of(
            suppliers = listOf(other, supplier),
            products = listOf(water, soda, juice),
            countedUnits = mapOf(water.id to 5, soda.id to 0, juice.id to 40),
            packages = mapOf(juice.id to 1, water.id to 3, soda.id to 2),
        )

        assertThat(orders).containsExactly(
            SupplierOrder(other, listOf(OrderItem(soda, countedUnits = 0, packages = 2))),
            SupplierOrder(
                supplier,
                listOf(OrderItem(water, countedUnits = 5, packages = 3), OrderItem(juice, countedUnits = 40, packages = 1)),
            ),
        )
    }

    @Test
    fun `a product without packages is left out, and so is a supplier without products`() {
        val orders = CountOrder.of(
            suppliers = listOf(supplier, other),
            products = listOf(water, soda, juice),
            countedUnits = mapOf(water.id to 5, soda.id to 0, juice.id to 0),
            packages = mapOf(water.id to 1, soda.id to 0),
        )

        assertThat(orders).containsExactly(
            SupplierOrder(supplier, listOf(OrderItem(water, countedUnits = 5, packages = 1))),
        )
    }

    @Test
    fun `a product that is not in the count cannot be ordered`() {
        val orders = CountOrder.of(listOf(supplier), listOf(water), countedUnits = emptyMap(), packages = mapOf(water.id to 1))

        assertThat(orders).isEmpty()
    }

    @Test
    fun `what was deleted since the count cannot be ordered`() {
        val deleted = product("Cha gelado", isDeleted = true)

        val orders = CountOrder.of(
            suppliers = listOf(supplier, other.copy(isDeleted = true)),
            products = listOf(deleted, soda),
            countedUnits = mapOf(deleted.id to 1, soda.id to 1),
            packages = mapOf(deleted.id to 1, soda.id to 1),
        )

        assertThat(orders).isEmpty()
    }

    @Test
    fun `negative packages are refused`() {
        assertFailure {
            CountOrder.of(listOf(supplier), listOf(water), mapOf(water.id to 5), packages = mapOf(water.id to -1))
        }.isInstanceOf<IllegalArgumentException>()
    }
}
