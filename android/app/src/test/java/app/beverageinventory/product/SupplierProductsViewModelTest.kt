package app.beverageinventory.product

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.domain.PackageType
import app.beverageinventory.supplier.CatalogOnThisPhone
import app.beverageinventory.supplier.SupplierItem
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The products of a supplier, on the real catalog. */
@RunWith(AndroidJUnit4::class)
class SupplierProductsViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = CatalogOnThisPhone(SessionFakes.clock)

    private val manager = UUID.randomUUID()
    private val supplier = aSupplier(name = "Aurora").copy(whatsapp = "5511900000000", notes = null)
    private val viewModel by lazy { SupplierProductsViewModel(supplier.id, phone.catalog) }

    @Test
    fun itIsLoadingUntilTheSupplierIsRead() = runTest {
        phone.catalog.saveSupplier(supplier, manager)

        assertThat(viewModel.uiState.value).isEqualTo(SupplierProductsUiState(supplier = null))
    }

    @Test
    fun theListFollowsTheProductsOfTheSupplierOnThisPhone() = runTest {
        phone.catalog.saveSupplier(supplier, manager)
        phone.catalog.saveProduct(aProduct(UUID.randomUUID(), name = "De outro fornecedor"), manager)
        val juice = aProduct(supplier.id, name = "Suco de uva")
        val water = aProduct(supplier.id, name = "Água com gás")
            .copy(description = null, packageType = PackageType.UNIT, unitsPerPackage = 1)

        viewModel.uiState.test {
            val empty = awaitUntil { it.supplier != null }
            assertThat(empty.supplier).isEqualTo(SupplierItem(supplier.id, "Aurora", "(11) 90000-0000", null))
            assertThat(empty.products).isEmpty()

            phone.catalog.saveProduct(juice, manager)
            phone.catalog.saveProduct(water, manager)

            assertThat(awaitUntil { it.products.size == 2 }.products).containsExactly(
                ProductItem(water.id, "Água com gás", null, PackageType.UNIT, 1),
                ProductItem(juice.id, "Suco de uva", "Garrafa de 1 litro", PackageType.BUNDLE, 6),
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aChangeOfTheSupplierShowsToo() = runTest {
        phone.catalog.saveSupplier(supplier, manager)

        viewModel.uiState.test {
            awaitUntil { it.supplier?.name == "Aurora" }
            phone.catalog.saveSupplier(supplier.copy(name = "Boreal"), manager)
            awaitUntil { it.supplier?.name == "Boreal" }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun theScreenClosesOnceTheSupplierIsDeleted() = runTest {
        phone.catalog.saveSupplier(supplier, manager)

        viewModel.uiState.test {
            assertThat(awaitUntil { it.supplier != null }.gone).isFalse()
            phone.catalog.deleteSupplier(supplier.id, SessionFakes.NOW, manager)
            awaitUntil { it.gone }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun anItemLeavesItsTextsOutOfItsText() {
        val text = ProductItem(UUID.randomUUID(), "Suco de uva", "Garrafa", PackageType.BOX, 6).toString()

        assertThat(listOf("Suco", "Garrafa").any { it in text }).isFalse()
    }

    /**
     * The supplier and its products are two queries, so a change can take more than one state.
     * The loading state may or may not come first: a StateFlow may skip it (see SyncIndicatorViewModelTest).
     */
    private suspend fun ReceiveTurbine<SupplierProductsUiState>.awaitUntil(
        condition: (SupplierProductsUiState) -> Boolean,
    ): SupplierProductsUiState {
        while (true) {
            val state = awaitItem()
            if (condition(state)) return state
        }
    }
}
