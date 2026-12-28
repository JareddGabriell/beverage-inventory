package app.beverageinventory.history

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.UserEntity
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.sync.CountHistoryRepository
import app.beverageinventory.data.sync.SyncPhone
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.Clock
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The history list, on the real database and session (#66). */
@RunWith(AndroidJUnit4::class)
class CountHistoryViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = SyncPhone()

    /** 12:00 UTC is 09:00 in São Paulo, so the time shows on the phone's own clock. */
    private val clock = Clock.fixed(SessionFakes.NOW, ZoneId.of("America/Sao_Paulo"))

    private val me = UUID.randomUUID()

    private val viewModel by lazy {
        CountHistoryViewModel(CountHistoryRepository(phone.database, phone.sessions), clock)
    }

    @Test
    fun itIsLoadingUntilTheHistoryIsRead() = runTest {
        phone.signIn(me)

        assertThat(viewModel.uiState.value.counts).isNull()
    }

    @Test
    fun aPhoneWithoutCountsHasAnEmptyHistory() = runTest {
        phone.signIn(me)

        viewModel.uiState.test { assertThat(awaitLoaded().counts).isEqualTo(emptyList()) }
    }

    /** One saved here, which waits to be sent, and one of another phone, which a pull brings while the list shows. */
    @Test
    fun theCountsOfEveryPhoneShowNewestFirst() = runTest {
        phone.signIn(me)
        val bruno = UserEntity(UUID.randomUUID(), "Bruno Lima", active = true)
        val aurora = aSupplier(name = "Distribuidora Aurora")
        phone.database.userDao().upsert(bruno)
        phone.database.supplierDao().upsert(aurora)
        val mine = phone.count(author = me, supplierId = aurora.id)
        val myItem = HistoryItem(mine, "Distribuidora Aurora", SessionFakes.NAME, "14/03/2026 09:00", 1, hasNotes = false)

        viewModel.uiState.test {
            assertThat(awaitLoaded().counts).isEqualTo(listOf(myItem))

            val pulled = aCount(countedAt = SessionFakes.NOW.plusSeconds(3600), authorId = bruno.id).copy(supplierId = aurora.id)
            val lines = listOf(anItem(pulled.id, note = "2 trincadas"), anItem(pulled.id))
            phone.database.countDao().insertIfAbsent(pulled, lines)

            assertThat(awaitItem().counts).isEqualTo(
                listOf(
                    HistoryItem(pulled.id, "Distribuidora Aurora", "Bruno Lima", "14/03/2026 10:00", 2, hasNotes = true),
                    myItem,
                ),
            )
        }
    }

    @Test
    fun whatThisPhoneDoesNotKnowHasNoName() = runTest {
        phone.signIn(me)
        val count = phone.count()

        viewModel.uiState.test {
            assertThat(awaitLoaded().counts).isEqualTo(
                listOf(HistoryItem(count, supplier = null, author = null, "14/03/2026 09:00", 1, hasNotes = false)),
            )
        }
    }

    /** The first state after the loading one, which a StateFlow may skip (see SyncIndicatorViewModelTest). */
    private suspend fun ReceiveTurbine<CountHistoryUiState>.awaitLoaded(): CountHistoryUiState {
        val first = awaitItem()
        return if (first.counts == null) awaitItem() else first
    }
}
