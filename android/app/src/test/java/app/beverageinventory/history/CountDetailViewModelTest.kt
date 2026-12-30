package app.beverageinventory.history

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.StockCountEntity
import app.beverageinventory.data.local.UserEntity
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.sync.CountHistoryRepository
import app.beverageinventory.data.sync.SendResult
import app.beverageinventory.data.sync.SendStatus
import app.beverageinventory.data.sync.SyncPhone
import app.beverageinventory.data.sync.answered
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import java.time.Clock
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** One count of the history, on the real database, outbox and sender (#66). */
@RunWith(AndroidJUnit4::class)
class CountDetailViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = SyncPhone()

    /** 12:00 UTC is 09:00 in São Paulo, so the time shows on the phone's own clock. */
    private val clock = Clock.fixed(SessionFakes.NOW, ZoneId.of("America/Sao_Paulo"))

    private val me = UUID.randomUUID()

    /** A count of another phone is not in the outbox of this one: the server has it. */
    @Test
    fun aCountOfAnotherPhoneShowsItsProductsAndIsSent() = runTest {
        phone.signIn(me)
        val bruno = UserEntity(UUID.randomUUID(), "bruno", active = true)
        val aurora = aSupplier(name = "Distribuidora Aurora")
        val juice = aProduct(aurora.id, name = "Suco de uva")
        phone.database.userDao().upsert(bruno)
        phone.database.supplierDao().upsert(aurora)
        phone.database.productDao().upsert(juice)
        val count = StockCountEntity(UUID.randomUUID(), bruno.id, SessionFakes.NOW)
        val known = anItem(count.id, juice.id, quantity = 12, note = "2 trincadas")
        val unknown = anItem(count.id, quantity = 0)
        phone.database.countDao().insertIfAbsent(count, listOf(unknown, known))

        viewModel(count.id).uiState.test {
            assertThat(awaitLoaded()).isEqualTo(
                CountDetail(
                    author = "bruno",
                    time = "14/03/2026 09:00",
                    status = SendStatus.Sent,
                    products = listOf(
                        CountedProduct(juice.id, "Suco de uva", units = 12, note = "2 trincadas"),
                        CountedProduct(unknown.productId, name = null, units = 0, note = null),
                    ),
                ),
            )
        }
    }

    /** The current units (#133). Who edited what comes with #135. */
    @Test
    fun anEditedCountShowsTheUnitsOfNow() = runTest {
        phone.signIn(me)
        val product = UUID.randomUUID()
        val count = phone.count(author = me, productId = product)
        phone.edit(count, author = me, productId = product)

        viewModel(count).uiState.test {
            assertThat(awaitLoaded().products.map { it.units }).containsExactly(12)
        }
    }

    /** The answer of the first push is lost, so the phone cannot know, and the resend is a duplicate. */
    @Test
    fun aCountOfThisPhoneIsPendingUntilTheServerAcknowledgesIt() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me)
        phone.count(author = me)

        viewModel(count).uiState.test {
            val pending = awaitLoaded()
            assertThat(pending.status).isEqualTo(SendStatus.Pending)
            assertThat(pending.author).isEqualTo(SessionFakes.USERNAME)

            phone.losesAnswers = true
            assertThat(phone.sender.send()).isEqualTo(SendResult.TryAgain)
            expectNoEvents()

            phone.losesAnswers = false
            assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
            assertThat(awaitItem().count).isEqualTo(pending.copy(status = SendStatus.Sent))
        }
    }

    @Test
    fun aRejectedCountSaysTheReason() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me)
        phone.resultOf = { it.answered("invalid", "UNKNOWN_PRODUCT") }
        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        viewModel(count).uiState.test {
            assertThat(awaitLoaded().status).isEqualTo(SendStatus.Rejected("UNKNOWN_PRODUCT"))
        }
    }

    private fun viewModel(countId: UUID) =
        CountDetailViewModel(countId, CountHistoryRepository(phone.database, phone.sessions), clock)

    /** The first count after the loading state, which a StateFlow may skip (see SyncIndicatorViewModelTest). */
    private suspend fun ReceiveTurbine<CountDetailUiState>.awaitLoaded(): CountDetail {
        val shown = awaitItem().count ?: awaitItem().count
        assertThat(shown).isNotNull()
        return shown!!
    }
}
