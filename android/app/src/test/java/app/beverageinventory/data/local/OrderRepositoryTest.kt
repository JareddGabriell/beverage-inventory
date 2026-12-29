package app.beverageinventory.data.local

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.domain.OrderItem
import app.beverageinventory.domain.PackageType
import app.beverageinventory.domain.Product
import app.beverageinventory.domain.StockLevels
import app.beverageinventory.domain.Supplier
import app.beverageinventory.domain.SupplierOrder
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** The suggested orders on an in-memory Room database (#67). The rules themselves are in SuggestedOrderTest. */
@RunWith(AndroidJUnit4::class)
class OrderRepositoryTest {

    private val database = inMemoryDatabase()
    private val orders = OrderRepository(database)

    private val aurora = aSupplier(name = "Aurora")
    private val boreal = aSupplier(name = "Boreal")

    /** Each with 6 units per package, minimum 10 and target 24. */
    private val juice = aProduct(aurora.id, name = "Suco de uva")
    private val water = aProduct(aurora.id, name = "Água com gás")
    private val soda = aProduct(boreal.id, name = "Refrigerante")

    @After
    fun closeDatabase() = database.close()

    @Test
    fun aLowProductIsOrderedFromItsSupplierUpToTheTarget() = runTest {
        store(listOf(aurora), listOf(juice))
        count(juice to 7)

        // 24 - 7 = 17 units: two packages hold 12, so three.
        val product = Product(juice.id, aurora.id, "Suco de uva", PackageType.BUNDLE, unitsPerPackage = 6, StockLevels(minimum = 10, target = 24))
        assertThat(orders.observeOrders().first()).containsExactly(
            SupplierOrder(
                Supplier(aurora.id, "Aurora", whatsapp = "5500900000000"),
                listOf(OrderItem(product, countedUnits = 7, packages = 3)),
            ),
        )
    }

    /** By name, as the language of the phone sorts: "Água" comes before "Suco". */
    @Test
    fun theSuppliersAndTheirProductsAreByName() = runTest {
        store(listOf(boreal, aurora), listOf(soda, juice, water))
        count(soda to 0)
        count(juice to 0, water to 0)

        assertThat(orders.observeOrders().first().map { order -> order.supplier.name to order.items.map { it.product.name } })
            .containsExactly("Aurora" to listOf("Água com gás", "Suco de uva"), "Boreal" to listOf("Refrigerante"))
    }

    /** The count of another phone arrives in a pull, sometimes after a newer one of this phone. */
    @Test
    fun theLatestCountOfAnyPhoneDecidesWhateverTheOrderOfArrival() = runTest {
        store(listOf(aurora), listOf(juice, water))
        count(juice to 20, at = EDITED_AT.plusSeconds(60))
        count(juice to 0, water to 9, at = EDITED_AT)

        val items = orders.observeOrders().first().single().items
        assertThat(items.map { it.product.id to it.countedUnits }).containsExactly(water.id to 9)
    }

    @Test
    fun whatIsDeletedOrHasNoLevelsOrWasNeverCountedIsLeftOut() = runTest {
        val gone = aSupplier(name = "Cristal", deletedAt = EDITED_AT)
        val ofGone = aProduct(gone.id)
        val deleted = aProduct(aurora.id, name = "Chá", deletedAt = EDITED_AT)
        val noLevels = aProduct(aurora.id, name = "Café").copy(minStock = null, targetStock = null)
        store(listOf(aurora, gone), listOf(ofGone, deleted, noLevels, water, juice))
        count(ofGone to 0, deleted to 0, noLevels to 0, juice to 0)

        assertThat(orders.observeOrders().first().flatMap { it.items }.map { it.product.id }).containsExactly(juice.id)
    }

    @Test
    fun theOrderOfASupplierFollowsTheCountsAndEndsWhenTheStockIsBack() = runTest {
        store(listOf(aurora, boreal), listOf(juice, soda))
        count(soda to 0)

        orders.observeOrder(aurora.id).test {
            assertThat(awaitItem()).isNull()

            count(juice to 7)
            assertThat(awaitItem()?.items?.map { it.product.id to it.packages }).isEqualTo(listOf(juice.id to 3))

            count(juice to 24, at = EDITED_AT.plusSeconds(60))
            assertThat(awaitItem()).isNull()
        }
    }

    private suspend fun store(suppliers: List<SupplierEntity>, products: List<ProductEntity>) {
        suppliers.forEach { database.supplierDao().upsert(it) }
        products.forEach { database.productDao().upsert(it) }
    }

    /** A count made by some phone. */
    private suspend fun count(vararg units: Pair<ProductEntity, Int>, at: Instant = EDITED_AT) {
        val count = aCount(countedAt = at, authorId = UUID.randomUUID())
        database.countDao().insertIfAbsent(count, units.map { (product, quantity) -> anItem(count.id, product.id, quantity) })
    }
}
