package app.beverageinventory.data.local

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.network.NetworkModule
import app.beverageinventory.domain.PackageType
import app.beverageinventory.domain.Product
import app.beverageinventory.domain.Supplier
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** What an order starts from, on an in-memory Room database (#121). The rules of the order are in CountOrderTest. */
@RunWith(AndroidJUnit4::class)
class OrderRepositoryTest {

    private val database = inMemoryDatabase()
    private val orders = OrderRepository(database, OutboxWriter(database, Clock.systemUTC()), NetworkModule.json())

    private val aurora = aSupplier(name = "Aurora")
    private val boreal = aSupplier(name = "Boreal")
    private val juice = aProduct(aurora.id, name = "Suco de uva")
    private val water = aProduct(aurora.id, name = "Água com gás")
    private val soda = aProduct(boreal.id, name = "Refrigerante")

    @After
    fun closeDatabase() = database.close()

    /** By name, as the language of the phone sorts: "Água" comes before "Refrigerante". */
    @Test
    fun aCountHasItsProductsAndTheSuppliersByName() = runTest {
        store(listOf(boreal, aurora), listOf(soda, juice, water))
        val count = count(juice to 7, soda to 0, water to 30)

        val stock = orders.observeCount(count).first()

        assertThat(stock.lines.map { it.productId to it.units })
            .containsExactly(water.id to 30, soda.id to 0, juice.id to 7)
        assertThat(stock.lines.last().product).isEqualTo(
            Product(juice.id, aurora.id, "Suco de uva", PackageType.BUNDLE, unitsPerPackage = 6),
        )
        assertThat(stock.suppliers).containsExactly(
            Supplier(aurora.id, "Aurora", whatsapp = "5500900000000"),
            Supplier(boreal.id, "Boreal", whatsapp = "5500900000000"),
        )
    }

    @Test
    fun onlyTheProductsOfThatCountAreThere() = runTest {
        store(listOf(aurora), listOf(juice, water))
        val count = count(juice to 7)
        count(juice to 1, water to 2)

        assertThat(orders.observeCount(count).first().lines.map { it.productId to it.units }).containsExactly(juice.id to 7)
    }

    /** A count may also name a product that was refused by the server and removed from this phone (#60). */
    @Test
    fun aProductThatIsGoneStaysInTheCountMarkedAndTheUnknownOnesAreLast() = runTest {
        val deleted = aProduct(aurora.id, name = "Chá gelado", deletedAt = EDITED_AT)
        val neverSynced = aProduct(aurora.id, name = "Absinto")
        store(listOf(aurora), listOf(juice, deleted))
        val count = count(neverSynced to 3, deleted to 2, juice to 7)

        assertThat(orders.observeCount(count).first().lines.map { Triple(it.productId, it.units, it.product?.isDeleted) })
            .containsExactly(Triple(deleted.id, 2, true), Triple(juice.id, 7, false), Triple(neverSynced.id, 3, null))
    }

    /** Marked and not left out: a supplier that is missing has not reached this phone yet, which is another thing. */
    @Test
    fun aSupplierDeletedAfterTheCountStaysMarked() = runTest {
        store(listOf(aurora), listOf(juice))
        val count = count(juice to 7)

        orders.observeCount(count).test {
            assertThat(awaitItem().suppliers.map { it.id to it.isDeleted }).containsExactly(aurora.id to false)

            database.supplierDao().upsert(aurora.copy(deletedAt = EDITED_AT))

            assertThat(awaitItem().suppliers.map { it.id to it.isDeleted }).containsExactly(aurora.id to true)
        }
    }

    /** An order starts from the units of now (#133). */
    @Test
    fun anEditedCountHasItsCurrentUnits() = runTest {
        store(listOf(aurora), listOf(juice, water))
        val count = count(juice to 7)
        database.countDao().insertEdit(anEdit(count, juice.id, newQuantity = 12))
        database.countDao().insertEdit(anEdit(count, water.id, newQuantity = 4, oldQuantity = null))

        assertThat(orders.observeCount(count).first().lines.map { it.productId to it.units })
            .containsExactly(water.id to 4, juice.id to 12)
    }

    private suspend fun store(suppliers: List<SupplierEntity>, products: List<ProductEntity>) {
        suppliers.forEach { database.supplierDao().upsert(it) }
        products.forEach { database.productDao().upsert(it) }
    }

    /** A count made by some phone. */
    private suspend fun count(vararg units: Pair<ProductEntity, Int>): UUID {
        val count = aCount()
        database.countDao().insertIfAbsent(count, units.map { (product, quantity) -> anItem(count.id, product.id, quantity) })
        return count.id
    }
}
