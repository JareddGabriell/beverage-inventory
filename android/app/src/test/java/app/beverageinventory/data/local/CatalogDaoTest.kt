package app.beverageinventory.data.local

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** Suppliers and products on an in-memory Room database (Robolectric). */
@RunWith(AndroidJUnit4::class)
class CatalogDaoTest {

    private val database = inMemoryDatabase()
    private val suppliers = database.supplierDao()
    private val products = database.productDao()

    @After
    fun closeDatabase() = database.close()

    @Test
    fun observersSeeEverySupplierWrite() = runTest {
        val supplier = aSupplier(name = "Aurora")
        val renamed = supplier.copy(name = "Aurora Bebidas", whatsapp = null, notes = null)

        suppliers.observeAll().test {
            assertThat(awaitItem()).isEmpty()

            suppliers.upsert(supplier)
            assertThat(awaitItem()).containsExactly(supplier)

            suppliers.upsert(renamed)
            assertThat(awaitItem()).containsExactly(renamed)
        }
    }

    @Test
    fun suppliersAreSortedAsPortugueseReadersExpect() = runTest {
        val names = listOf("Zênite", "água Clara", "Bebidas do Vale", "Ártico", "aurora")
        names.forEach { suppliers.upsert(aSupplier(name = it)) }

        assertThat(suppliers.observeAll().first().map { it.name })
            .containsExactly("água Clara", "Ártico", "aurora", "Bebidas do Vale", "Zênite")
    }

    @Test
    fun aDeletedSupplierIsNotListed() = runTest {
        val kept = aSupplier(name = "Aurora")
        suppliers.upsert(kept)
        suppliers.upsert(aSupplier(name = "Boreal", deletedAt = EDITED_AT))

        assertThat(suppliers.observeAll().first()).containsExactly(kept)
    }

    @Test
    fun observersSeeEveryProductWrite() = runTest {
        val supplier = aSupplier()
        val product = aProduct(supplier.id)
        val withoutStockLevels = product.copy(description = null, minStock = null, targetStock = null)

        products.observeBySupplier(supplier.id).test {
            assertThat(awaitItem()).isEmpty()

            products.upsert(product)
            assertThat(awaitItem()).containsExactly(product)

            products.upsert(withoutStockLevels)
            assertThat(awaitItem()).containsExactly(withoutStockLevels)
        }
    }

    @Test
    fun theProductsOfASupplierAreSortedAndLeaveOutDeletedAndOtherSuppliers() = runTest {
        val supplier = aSupplier()
        val water = aProduct(supplier.id, name = "Água")
        val juice = aProduct(supplier.id, name = "suco")
        val soda = aProduct(supplier.id, name = "Refrigerante")
        listOf(
            juice,
            soda,
            water,
            aProduct(supplier.id, name = "Chá", deletedAt = EDITED_AT),
            aProduct(aSupplier().id, name = "Café"),
        ).forEach { products.upsert(it) }

        assertThat(products.observeBySupplier(supplier.id).first()).containsExactly(water, soda, juice)
    }

    /** A pull page can bring a product before its supplier (LANDMINE in AppDatabase). */
    @Test
    fun aProductCanArriveBeforeItsSupplier() = runTest {
        val supplier = aSupplier()
        val product = aProduct(supplier.id)

        products.upsert(product)
        suppliers.upsert(supplier)

        assertThat(products.observeBySupplier(supplier.id).first()).containsExactly(product)
    }
}
