package app.beverageinventory.order

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.OrderRepository
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.supplier.CatalogOnThisPhone
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The list of suggested orders, on the real local data (#67). */
@RunWith(AndroidJUnit4::class)
class OrdersViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = CatalogOnThisPhone(SessionFakes.clock)

    private val viewModel by lazy { OrdersViewModel(OrderRepository(phone.database)) }

    @Test
    fun itIsLoadingUntilTheOrdersAreRead() = assertThat(viewModel.uiState.value.orders).isNull()

    @Test
    fun withoutALowProductThereIsNothingToOrder() = runTest {
        viewModel.uiState.test { assertThat(awaitLoaded().orders).isEqualTo(emptyList()) }
    }

    /** The count can come from another phone while the list shows. */
    @Test
    fun aSupplierEntersTheListWithHowManyProductsToOrder() = runTest {
        val aurora = aSupplier(name = "Aurora")
        val products = listOf(aProduct(aurora.id, name = "Suco"), aProduct(aurora.id, name = "Chá"), aProduct(aurora.id, name = "Soda"))
        phone.database.supplierDao().upsert(aurora)
        products.forEach { phone.database.productDao().upsert(it) }

        viewModel.uiState.test {
            assertThat(awaitLoaded().orders).isEqualTo(emptyList())

            val pulled = aCount()
            val units = listOf(0, 10, 11)
            phone.database.countDao()
                .insertIfAbsent(pulled, products.zip(units) { product, quantity -> anItem(pulled.id, product.id, quantity) })

            assertThat(awaitItem().orders).isEqualTo(listOf(OrderSummary(aurora.id, "Aurora", products = 2)))
        }
    }

    /** The first state after the loading one, which a StateFlow may skip (see SyncIndicatorViewModelTest). */
    private suspend fun ReceiveTurbine<OrdersUiState>.awaitLoaded(): OrdersUiState {
        val first = awaitItem()
        return if (first.orders == null) awaitItem() else first
    }
}
