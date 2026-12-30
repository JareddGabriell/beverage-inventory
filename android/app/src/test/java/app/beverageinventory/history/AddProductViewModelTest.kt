package app.beverageinventory.history

import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anEdit
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.sync.CountHistoryRepository
import app.beverageinventory.data.sync.SendResult
import app.beverageinventory.data.sync.SyncPhone
import app.beverageinventory.data.sync.answered
import app.beverageinventory.testing.MainDispatcherRule
import app.beverageinventory.testing.awaitUntil
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The products a report left out, on the real database (#135). */
@RunWith(AndroidJUnit4::class)
class AddProductViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = SyncPhone()

    private val me = UUID.randomUUID()
    private val aurora = aSupplier(name = "Aurora")
    private val juice = aProduct(aurora.id, name = "Suco de uva")
    private val water = aProduct(aurora.id, name = "Água com gás")
    private val soda = aProduct(aurora.id, name = "Refrigerante")
    private val gone = aProduct(aurora.id, name = "Chá gelado", deletedAt = SessionFakes.NOW)

    @Before
    fun storeTheCatalog() = runBlocking {
        phone.database.supplierDao().upsert(aurora)
        listOf(juice, water, soda, gone).forEach { phone.database.productDao().upsert(it) }
    }

    @Test
    fun itListsTheProductsOfTheCatalogThatTheReportDoesNotHave() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)

        viewModel(count).uiState.test {
            assertThat(awaitUntil { it.products != null }.products!!).containsExactly(
                LeftOutProduct(water.id, "Água com gás", "Aurora"),
                LeftOutProduct(soda.id, "Refrigerante", "Aurora"),
            )

            // Another phone adds one.
            phone.database.countDao().insertEditIfAbsent(anEdit(count, soda.id, oldQuantity = null))
            assertThat(awaitUntil { it.products!!.size == 1 }.shown.map { it.id }).containsExactly(water.id)
        }
    }

    @Test
    fun theSearchFindsAProductByItsNameAndSurvivesTheEndOfTheProcess() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        val saved = SavedStateHandle()
        val before = viewModel(count, saved)
        before.uiState.test {
            awaitUntil { it.products != null }
            before.onSearchChange("agua")
            assertThat(awaitItem().shown.map { it.id }).containsExactly(water.id)
        }

        viewModel(count, saved).uiState.test {
            val restored = awaitUntil { it.products != null }
            assertThat(restored.search).isEqualTo("agua")
            assertThat(restored.shown.map { it.id }).containsExactly(water.id)
        }
    }

    @Test
    fun aReportWithEveryProductHasNoneToAdd() = runTest {
        phone.signIn(me, role = "manager")
        val count = aCount()
        val items = listOf(juice, water, soda).map { anItem(count.id, it.id) }
        phone.database.countDao().insertIfAbsent(count, items)

        viewModel(count.id).uiState.test { assertThat(awaitUntil { it.products != null }.products!!).isEmpty() }
    }

    @Test
    fun itClosesForWhoCannotEditTheReport() = runTest {
        phone.signIn(me)
        val count = aCount()
        phone.database.countDao().insertIfAbsent(count, listOf(anItem(count.id, juice.id)))

        viewModel(count.id).uiState.test { awaitUntil { it.finished } }
    }

    @Test
    fun itClosesWhenTheServerRefusesTheReportMeanwhile() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)

        viewModel(count).uiState.test {
            assertThat(awaitUntil { it.products != null }.finished).isFalse()
            phone.resultOf = { it.answered("invalid", "NO_ITEMS") }
            assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
            awaitUntil { it.finished }
        }
    }

    private fun viewModel(count: UUID, saved: SavedStateHandle = SavedStateHandle()) =
        AddProductViewModel(count, CountHistoryRepository(phone.database, phone.sessions), phone.catalog, saved)
}
