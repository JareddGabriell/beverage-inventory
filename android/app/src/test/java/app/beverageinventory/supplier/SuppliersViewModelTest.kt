package app.beverageinventory.supplier

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The supplier list, on the real catalog. */
@RunWith(AndroidJUnit4::class)
class SuppliersViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = CatalogOnThisPhone(SessionFakes.clock)

    private val viewModel by lazy { SuppliersViewModel(phone.catalog) }
    private val manager = UUID.randomUUID()

    @Test
    fun itIsLoadingUntilTheSuppliersAreRead() = runTest {
        assertThat(viewModel.uiState.value.suppliers).isNull()
    }

    @Test
    fun theListFollowsTheSuppliersOnThisPhone() = runTest {
        val aurora = aSupplier(name = "Distribuidora Aurora").copy(whatsapp = "5511900000000", notes = "Entrega às terças")
        val water = aSupplier(name = "Águas da Serra").copy(whatsapp = null, notes = null)

        viewModel.uiState.test {
            assertThat(awaitLoaded()).isEqualTo(SuppliersUiState(suppliers = emptyList()))

            phone.catalog.saveSupplier(aurora, manager)
            assertThat(awaitItem().suppliers).isNotNull()
                .containsExactly(SupplierItem(aurora.id, "Distribuidora Aurora", "(11) 90000-0000", "Entrega às terças"))

            phone.catalog.saveSupplier(water, manager)
            assertThat(awaitItem().suppliers?.map { it.name }).isEqualTo(listOf("Águas da Serra", "Distribuidora Aurora"))

            phone.catalog.deleteSupplier(aurora.id, SessionFakes.NOW, manager)
            assertThat(awaitItem().suppliers).isNotNull().containsExactly(SupplierItem(water.id, "Águas da Serra", null, null))
        }
    }

    @Test
    fun anItemLeavesItsTextsOutOfItsText() {
        val text = SupplierItem(UUID.randomUUID(), "Aurora", "(11) 90000-0000", "Entrega").toString()

        assertThat(listOf("Aurora", "90000", "Entrega").any { it in text }).isFalse()
    }

    /** The first state after the loading one, which a StateFlow may skip (see SyncIndicatorViewModelTest). */
    private suspend fun ReceiveTurbine<SuppliersUiState>.awaitLoaded(): SuppliersUiState {
        val first = awaitItem()
        return if (first.suppliers == null) awaitItem() else first
    }
}
