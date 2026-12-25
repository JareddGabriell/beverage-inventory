package app.beverageinventory.supplier

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.local.SupplierEntity
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The supplier editor of the manager, on the real catalog. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SupplierEditorViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = CatalogOnThisPhone(SessionFakes.clock)

    private val session = SessionFakes.session(role = "manager")
    private val store = InMemoryStore(session)
    private val stored = aSupplier(name = "Aurora", updatedAt = SessionFakes.NOW.minusSeconds(60))
        .copy(whatsapp = "5511900000000", notes = "Entrega às terças")

    @Test
    fun aNewSupplierIsStoredAndQueuedByTheManager() = runTest {
        val editor = editor()
        editor.onNameChange("  Distribuidora Aurora ")
        editor.onWhatsappChange("(11) 90000-0000")
        editor.onNotesChange(" Entrega às terças\n")

        editor.uiState.test {
            assertThat(awaitItem().canSave).isTrue()
            editor.onSave()
            assertThat(awaitItem().writing).isTrue()
            assertThat(awaitItem().finished).isTrue()
        }

        val saved = suppliers().single()
        assertThat(saved).isEqualTo(
            SupplierEntity(
                id = saved.id,
                name = "Distribuidora Aurora",
                whatsapp = "5511900000000",
                notes = "Entrega às terças",
                updatedAt = SessionFakes.NOW,
                deletedAt = null,
            ),
        )
        val entry = phone.database.outboxDao().pending().single()
        assertThat(entry.entityId).isEqualTo(saved.id)
        assertThat(entry.authorId).isEqualTo(UUID.fromString(session.userId))
    }

    @Test
    fun theWhatsappAndTheNotesAreOptional() = runTest {
        val editor = editor()
        editor.onNameChange("Aurora")
        editor.onWhatsappChange("  ")

        editor.onSave()
        editor.uiState.first { it.finished }

        assertThat(suppliers().single().whatsapp).isNull()
        assertThat(suppliers().single().notes).isNull()
    }

    @Test
    fun theNameIsRequired() = runTest {
        val editor = editor()
        editor.onNameChange("   ")

        assertThat(editor.uiState.value.canSave).isFalse()
        editor.onSave()

        assertThat(editor.uiState.value.writing).isFalse()
        assertThat(suppliers()).isEmpty()
    }

    @Test
    fun aNumberThatIsNotValidIsRefusedUntilItChanges() = runTest {
        val editor = editor()
        editor.onNameChange("Aurora")
        editor.onWhatsappChange("90000-0000")
        assertThat(editor.uiState.value.whatsappRefused).isFalse()

        editor.onSave()

        assertThat(editor.uiState.value.whatsappRefused).isTrue()
        assertThat(editor.uiState.value.writing).isFalse()
        assertThat(suppliers()).isEmpty()
        editor.onWhatsappChange("190000-0000")
        assertThat(editor.uiState.value.whatsappRefused).isFalse()
    }

    /** The server refuses longer texts (PushRules), and the change would never leave this phone. */
    @Test
    fun theFieldsStopAtTheLimitsOfTheServer() = runTest {
        val editor = editor()

        editor.onNameChange("a".repeat(201))
        editor.onNotesChange("b".repeat(2001))

        assertThat(editor.uiState.value.name.length).isEqualTo(200)
        assertThat(editor.uiState.value.notes.length).isEqualTo(2000)
    }

    /** The same id both times: a second tap cannot make a second supplier. */
    @Test
    fun aDoubleTapSavesOnce() = runTest {
        val editor = editor()
        editor.onNameChange("Aurora")

        editor.onSave()
        editor.onSave()
        editor.uiState.first { it.finished }
        editor.onSave()

        assertThat(phone.database.outboxDao().pending().size).isEqualTo(1)
    }

    @Test
    fun anEditStartsWithWhatIsStoredAndKeepsTheId() = runTest {
        // Queues the read until the test waits, so it cannot end before the first state is looked at.
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        phone.database.supplierDao().upsert(stored)
        val editor = editor(stored.id)

        editor.uiState.test {
            assertThat(awaitItem()).isEqualTo(SupplierEditorUiState(exists = true, loading = true))
            assertThat(awaitItem()).isEqualTo(
                SupplierEditorUiState(
                    exists = true,
                    name = "Aurora",
                    whatsapp = "(11) 90000-0000",
                    notes = "Entrega às terças",
                ),
            )
        }
        editor.onNameChange("Boreal")
        editor.onSave()
        editor.uiState.first { it.finished }

        assertThat(suppliers()).containsExactly(stored.copy(name = "Boreal", updatedAt = SessionFakes.NOW))
    }

    /** Another phone deleted it after the list was drawn. */
    @Test
    fun theEditorOfASupplierThatIsGoneCloses() = runTest {
        phone.database.supplierDao().upsert(stored.copy(deletedAt = SessionFakes.NOW))

        editor(stored.id).uiState.first { it.finished }

        assertThat(phone.database.outboxDao().pending()).isEmpty()
    }

    @Test
    fun aDeleteAsksFirst() = runTest {
        phone.database.supplierDao().upsert(stored)
        val editor = editor(stored.id)
        editor.uiState.first { !it.loading }

        editor.onDelete()
        assertThat(editor.uiState.value.confirmingDelete).isTrue()
        editor.onDismissDelete()

        assertThat(editor.uiState.value.confirmingDelete).isFalse()
        assertThat(suppliers()).containsExactly(stored)
    }

    @Test
    fun aConfirmedDeleteTakesTheProductsToo() = runTest {
        val product = aProduct(stored.id)
        phone.database.supplierDao().upsert(stored)
        phone.database.productDao().upsert(product)
        val editor = editor(stored.id)
        editor.uiState.first { !it.loading }
        editor.onDelete()

        editor.onConfirmDelete()
        val state = editor.uiState.first { it.finished }

        assertThat(state.confirmingDelete).isFalse()
        assertThat(suppliers()).isEmpty()
        assertThat(phone.database.productDao().observeBySupplier(stored.id).first()).isEmpty()
        val queued = phone.database.outboxDao().pending()
        assertThat(queued.map { it.entityType }).containsExactly(OutboxEntityType.PRODUCT, OutboxEntityType.SUPPLIER)
        assertThat(queued.map { it.authorId }.distinct()).containsExactly(UUID.fromString(session.userId))
    }

    /** Regression test for #64: the save was newer than the delete, so it brought the supplier back without its products. */
    @Test
    fun aSupplierDeletedOnAnotherPhoneMeanwhileIsNotBroughtBack() = runTest {
        phone.database.supplierDao().upsert(stored)
        val editor = editor(stored.id)
        editor.uiState.first { !it.loading }
        editor.onNameChange("Boreal")
        phone.database.supplierDao().upsert(stored.copy(deletedAt = SessionFakes.NOW))

        editor.onSave()
        val state = editor.uiState.first { it.writing.not() }

        assertThat(state.deletedElsewhere).isTrue()
        assertThat(state.finished).isFalse()
        assertThat(state.canSave).isFalse()
        assertThat(state.exists).isFalse()
        assertThat(state.name).isEqualTo("Boreal")
        assertThat(suppliers()).isEmpty()
        assertThat(phone.database.outboxDao().pending()).isEmpty()
    }

    /** The session can end with the editor open; the app root then shows the login. */
    @Test
    fun nothingIsSavedOnceNobodyIsSignedIn() = runTest {
        val editor = editor()
        editor.onNameChange("Aurora")
        store.data.value = null

        editor.onSave()
        editor.uiState.first { !it.writing }

        assertThat(suppliers()).isEmpty()
    }

    @Test
    fun theStateLeavesTheTypedValuesOutOfItsText() {
        val text = SupplierEditorUiState(name = "Aurora", whatsapp = "11 90000", notes = "Entrega").toString()

        assertThat(listOf("Aurora", "90000", "Entrega").any { it in text }).isFalse()
    }

    private suspend fun suppliers(): List<SupplierEntity> = phone.database.supplierDao().observeAll().first()

    private fun editor(id: UUID? = null) = SupplierEditorViewModel(
        existingId = id,
        catalog = phone.catalog,
        sessions = SessionRepository(FakeAuthApi(), store, SessionFakes.clock),
        clock = SessionFakes.clock,
    )
}
