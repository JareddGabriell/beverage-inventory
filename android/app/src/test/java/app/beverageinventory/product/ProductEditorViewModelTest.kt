package app.beverageinventory.product

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.local.ProductEntity
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.domain.PackageType
import app.beverageinventory.domain.ProductProblem
import app.beverageinventory.supplier.CatalogOnThisPhone
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsOnly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The product editor of the manager, on the real catalog. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ProductEditorViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = CatalogOnThisPhone(SessionFakes.clock)

    private val session = SessionFakes.session(role = "manager")
    private val store = InMemoryStore(session)
    private val supplier = aSupplier()
    private val stored = aProduct(supplier.id, name = "Suco de uva").copy(updatedAt = SessionFakes.NOW.minusSeconds(60))

    @Before
    fun storeTheSupplier() = runBlocking { phone.database.supplierDao().upsert(supplier) }

    @Test
    fun aNewProductIsStoredAndQueuedByTheManager() = runTest {
        val editor = editor()
        editor.onNameChange("  Suco de uva ")
        editor.onDescriptionChange(" Garrafa de 1 litro\n")
        editor.onUnitsPerPackageChange("6")
        editor.onMinimumChange("10")
        editor.onTargetChange("24")

        editor.uiState.test {
            assertThat(awaitItem().canSave).isTrue()
            editor.onSave()
            assertThat(awaitItem().writing).isTrue()
            assertThat(awaitItem().finished).isTrue()
        }

        val saved = products().single()
        assertThat(saved).isEqualTo(
            ProductEntity(
                id = saved.id,
                supplierId = supplier.id,
                name = "Suco de uva",
                description = "Garrafa de 1 litro",
                packageType = PackageType.BOX,
                unitsPerPackage = 6,
                minStock = 10,
                targetStock = 24,
                updatedAt = SessionFakes.NOW,
                deletedAt = null,
            ),
        )
        val entry = phone.database.outboxDao().pending().single()
        assertThat(entry.entityType).isEqualTo(OutboxEntityType.PRODUCT)
        assertThat(entry.entityId).isEqualTo(saved.id)
        assertThat(entry.authorId).isEqualTo(UUID.fromString(session.userId))
    }

    @Test
    fun theDescriptionAndTheStockLevelsAreOptional() = runTest {
        val editor = editor()
        editor.onNameChange("Suco de uva")
        editor.onDescriptionChange("  ")
        editor.onUnitsPerPackageChange("1")

        editor.onSave()
        editor.uiState.first { it.finished }

        val saved = products().single()
        assertThat(saved.packageType).isEqualTo(PackageType.UNIT)
        assertThat(saved.description).isNull()
        assertThat(saved.minStock).isNull()
        assertThat(saved.targetStock).isNull()
    }

    @Test
    fun theNameIsRequired() = runTest {
        val editor = editor()
        editor.onNameChange("   ")
        editor.onUnitsPerPackageChange("6")

        assertThat(editor.uiState.value.canSave).isFalse()
        editor.onSave()

        assertThat(editor.uiState.value.writing).isFalse()
        assertThat(products()).isEmpty()
    }

    @Test
    fun numbersThatAreNotValidAreRefusedAndNothingIsSaved() = runTest {
        val editor = editor()
        editor.onNameChange("Suco de uva")
        editor.onMinimumChange("30")
        editor.onTargetChange("24")
        assertThat(editor.uiState.value.problems).isEmpty()

        editor.onSave()

        assertThat(editor.uiState.value.problems)
            .containsOnly(ProductProblem.UnitsPerPackageInvalid, ProductProblem.MinimumAboveTarget)
        assertThat(editor.uiState.value.writing).isFalse()
        assertThat(products()).isEmpty()
    }

    /** What is said about a pair goes when either of its fields changes. */
    @Test
    fun aProblemGoesWhenItsFieldChanges() = runTest {
        val editor = editor()
        editor.onNameChange("Suco de uva")
        editor.onMinimumChange("30")
        editor.onTargetChange("24")
        editor.onSave()

        editor.onTargetChange("36")
        assertThat(editor.uiState.value.problems).containsOnly(ProductProblem.UnitsPerPackageInvalid)
        editor.onUnitsPerPackageChange("6")
        assertThat(editor.uiState.value.problems).isEmpty()

        editor.onMinimumChange("x")
        editor.onTargetChange("y")
        editor.onSave()
        editor.onMinimumChange("1")
        assertThat(editor.uiState.value.problems).containsOnly(ProductProblem.TargetInvalid)
        editor.onTargetChange("")
        editor.onSave()
        assertThat(editor.uiState.value.problems).containsOnly(ProductProblem.TargetMissing)
        editor.onMinimumChange("")
        assertThat(editor.uiState.value.problems).isEmpty()
    }

    /** The server refuses longer texts (PushRules), and the change would never leave this phone. */
    @Test
    fun theTextsStopAtTheLimitsOfTheServer() = runTest {
        val editor = editor()

        editor.onNameChange("a".repeat(201))
        editor.onDescriptionChange("b".repeat(2001))

        assertThat(editor.uiState.value.name.length).isEqualTo(200)
        assertThat(editor.uiState.value.description.length).isEqualTo(2000)
    }

    @Test
    fun aDoubleTapSavesOnce() = runTest {
        val editor = editor()
        editor.onNameChange("Suco de uva")
        editor.onUnitsPerPackageChange("6")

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
        phone.database.productDao().upsert(stored)
        val editor = editor(stored.id)

        editor.uiState.test {
            assertThat(awaitItem()).isEqualTo(ProductEditorUiState(exists = true, loading = true))
            assertThat(awaitItem()).isEqualTo(
                ProductEditorUiState(
                    exists = true,
                    name = "Suco de uva",
                    description = "Garrafa de 1 litro",
                    unitsPerPackage = "6",
                    minimum = "10",
                    target = "24",
                ),
            )
        }
        editor.onMinimumChange("")
        editor.onTargetChange("")
        editor.onSave()
        editor.uiState.first { it.finished }

        assertThat(products())
            .containsExactly(stored.copy(minStock = null, targetStock = null, updatedAt = SessionFakes.NOW))
    }

    @Test
    fun theEditorOfAProductThatIsGoneCloses() = runTest {
        phone.database.productDao().upsert(stored.copy(deletedAt = SessionFakes.NOW))

        editor(stored.id).uiState.first { it.finished }

        assertThat(phone.database.outboxDao().pending()).isEmpty()
    }

    @Test
    fun aProductDeletedOnAnotherPhoneMeanwhileIsNotBroughtBack() = runTest {
        phone.database.productDao().upsert(stored)
        val editor = editor(stored.id)
        editor.uiState.first { !it.loading }
        phone.database.productDao().upsert(stored.copy(deletedAt = SessionFakes.NOW))

        editor.onSave()
        val state = editor.uiState.first { !it.writing }

        assertThat(state.productDeleted).isTrue()
        assertThat(state.exists).isFalse()
        assertThat(state.canSave).isFalse()
        assertThat(state.finished).isFalse()
        assertThat(products()).isEmpty()
        assertThat(phone.database.outboxDao().pending()).isEmpty()
    }

    @Test
    fun aProductOfASupplierDeletedMeanwhileIsNotSaved() = runTest {
        val editor = editor()
        editor.onNameChange("Suco de uva")
        editor.onUnitsPerPackageChange("6")
        phone.database.supplierDao().upsert(supplier.copy(deletedAt = SessionFakes.NOW))

        editor.onSave()
        val state = editor.uiState.first { !it.writing }

        assertThat(state.supplierDeleted).isTrue()
        assertThat(state.canSave).isFalse()
        assertThat(state.finished).isFalse()
        assertThat(products()).isEmpty()
        assertThat(phone.database.outboxDao().pending()).isEmpty()
    }

    @Test
    fun aDeleteAsksFirst() = runTest {
        phone.database.productDao().upsert(stored)
        val editor = editor(stored.id)
        editor.uiState.first { !it.loading }

        editor.onDelete()
        assertThat(editor.uiState.value.confirmingDelete).isTrue()
        editor.onDismissDelete()
        editor.onConfirmDelete()

        assertThat(editor.uiState.value.confirmingDelete).isFalse()
        assertThat(editor.uiState.value.writing).isFalse()
        assertThat(products()).containsExactly(stored)
    }

    @Test
    fun aConfirmedDeleteTakesTheProductAlone() = runTest {
        val other = aProduct(supplier.id, name = "Água com gás")
        phone.database.productDao().upsert(stored)
        phone.database.productDao().upsert(other)
        val editor = editor(stored.id)
        editor.uiState.first { !it.loading }
        editor.onDelete()

        editor.onConfirmDelete()
        editor.onConfirmDelete()
        val state = editor.uiState.first { it.finished || !it.writing }

        assertThat(state.finished).isTrue()
        assertThat(state.confirmingDelete).isFalse()
        assertThat(products()).containsExactly(other)
        assertThat(phone.database.supplierDao().observeAll().first()).containsExactly(supplier)
        val entry = phone.database.outboxDao().pending().single()
        assertThat(entry.entityId).isEqualTo(stored.id)
        assertThat(entry.authorId).isEqualTo(UUID.fromString(session.userId))
    }

    @Test
    fun aNewProductCannotBeDeleted() = runTest {
        val editor = editor()

        editor.onDelete()

        assertThat(editor.uiState.value.exists).isFalse()
        assertThat(editor.uiState.value.confirmingDelete).isFalse()
    }

    /** The session can end with the editor open; the app root then shows the login. */
    @Test
    fun nothingIsSavedOnceNobodyIsSignedIn() = runTest {
        val editor = editor()
        editor.onNameChange("Suco de uva")
        editor.onUnitsPerPackageChange("6")
        store.data.value = null

        editor.onSave()
        val state = editor.uiState.first { !it.writing }

        assertThat(state.name).isEqualTo("Suco de uva")
        assertThat(state.finished).isFalse()
        assertThat(products()).isEmpty()
    }

    /** The type is picked in the editor from #120 on. Until then an edit must not lose the one another build set. */
    @Test
    fun anEditKeepsThePackageTypeWhileItCanHoldTheUnits() = runTest {
        phone.database.productDao().upsert(stored.copy(packageType = PackageType.CRATE))
        val editor = editor(stored.id)
        editor.uiState.first { !it.loading }

        editor.onUnitsPerPackageChange("24")
        editor.onSave()
        editor.uiState.first { it.finished }

        assertThat(products().single().packageType).isEqualTo(PackageType.CRATE)
    }

    @Test
    fun aSingleUnitThatNowHoldsMoreBecomesABox() = runTest {
        phone.database.productDao().upsert(stored.copy(packageType = PackageType.UNIT, unitsPerPackage = 1))
        val editor = editor(stored.id)
        editor.uiState.first { !it.loading }

        editor.onUnitsPerPackageChange("6")
        editor.onSave()
        editor.uiState.first { it.finished }

        assertThat(products().single().packageType to products().single().unitsPerPackage).isEqualTo(PackageType.BOX to 6)
    }

    @Test
    fun theStateLeavesTheTypedValuesOutOfItsText() {
        val text = ProductEditorUiState(name = "Suco", description = "Garrafa", unitsPerPackage = "777").toString()

        assertThat(listOf("Suco", "Garrafa", "777").any { it in text }).isFalse()
    }

    private suspend fun products(): List<ProductEntity> =
        phone.database.productDao().observeBySupplier(supplier.id).first()

    private fun editor(id: UUID? = null) = ProductEditorViewModel(
        supplierId = supplier.id,
        existingId = id,
        catalog = phone.catalog,
        sessions = SessionRepository(FakeAuthApi(), store, SessionFakes.clock),
        clock = SessionFakes.clock,
    )
}
