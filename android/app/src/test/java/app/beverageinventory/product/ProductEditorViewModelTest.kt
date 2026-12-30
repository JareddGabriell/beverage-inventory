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
import assertk.assertions.doesNotContain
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
        editor.onPackageTypeChange(PackageType.CRATE)
        editor.onUnitsPerPackageChange("6")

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
                packageType = PackageType.CRATE,
                unitsPerPackage = 6,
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
    fun eachTypeIsStoredWithItsUnits() = runTest {
        for (type in PackageType.entries) {
            val editor = editor()
            editor.onNameChange(type.name)
            editor.onPackageTypeChange(type)
            if (type != PackageType.UNIT) editor.onUnitsPerPackageChange("12")
            editor.onSave()
            editor.uiState.first { it.finished || it.problems.isNotEmpty() }
        }

        assertThat(products().associate { it.name to (it.packageType to it.unitsPerPackage) }).isEqualTo(
            mapOf(
                "BOX" to (PackageType.BOX to 12),
                "BUNDLE" to (PackageType.BUNDLE to 12),
                "CRATE" to (PackageType.CRATE to 12),
                "UNIT" to (PackageType.UNIT to 1),
            ),
        )
    }

    /** The 1 comes from the app and not from the manager, so another type asks for its units again. */
    @Test
    fun aSingleUnitLocksTheUnitsAtOneAndAnotherTypeUnlocksThem() = runTest {
        val editor = editor()
        editor.onUnitsPerPackageChange("12")

        editor.uiState.test {
            assertThat(awaitItem().unitsLocked).isFalse()

            editor.onPackageTypeChange(PackageType.UNIT)
            val locked = awaitItem()
            assertThat(locked.packageType to locked.unitsPerPackage).isEqualTo(PackageType.UNIT to "1")
            assertThat(locked.unitsLocked).isTrue()

            editor.onUnitsPerPackageChange("6")
            expectNoEvents()

            editor.onPackageTypeChange(PackageType.BOX)
            val unlocked = awaitItem()
            assertThat(unlocked.packageType to unlocked.unitsPerPackage).isEqualTo(PackageType.BOX to "")
            assertThat(unlocked.unitsLocked).isFalse()
        }
    }

    @Test
    fun aChangeBetweenTheOtherTypesKeepsTheUnits() = runTest {
        val editor = editor()
        editor.onPackageTypeChange(PackageType.BOX)
        editor.onUnitsPerPackageChange("12")

        editor.onPackageTypeChange(PackageType.BUNDLE)

        val state = editor.uiState.value
        assertThat(state.packageType to state.unitsPerPackage).isEqualTo(PackageType.BUNDLE to "12")
    }

    @Test
    fun theDescriptionIsOptional() = runTest {
        val editor = editor()
        editor.onNameChange("Suco de uva")
        editor.onDescriptionChange("  ")
        editor.onPackageTypeChange(PackageType.BOX)
        editor.onUnitsPerPackageChange("6")

        editor.onSave()
        editor.uiState.first { it.finished }

        assertThat(products().single().description).isNull()
    }

    @Test
    fun theNameIsRequired() = runTest {
        val editor = editor()
        editor.onNameChange("   ")
        editor.onPackageTypeChange(PackageType.BOX)
        editor.onUnitsPerPackageChange("6")

        assertThat(editor.uiState.value.canSave).isFalse()
        editor.onSave()

        assertThat(editor.uiState.value.writing).isFalse()
        assertThat(products()).isEmpty()
    }

    @Test
    fun aPackageWithoutATypeOrItsUnitsIsRefusedAndNothingIsSaved() = runTest {
        val editor = editor()
        editor.onNameChange("Suco de uva")
        assertThat(editor.uiState.value.problems).isEmpty()

        editor.onSave()

        assertThat(editor.uiState.value.problems)
            .containsOnly(ProductProblem.PackageTypeMissing, ProductProblem.UnitsPerPackageInvalid)
        assertThat(editor.uiState.value.writing).isFalse()
        assertThat(products()).isEmpty()
    }

    @Test
    fun aProblemGoesWhenItsFieldChanges() = runTest {
        val editor = editor()
        editor.onNameChange("Suco de uva")
        editor.onSave()

        editor.onPackageTypeChange(PackageType.BOX)
        assertThat(editor.uiState.value.problems).containsOnly(ProductProblem.UnitsPerPackageInvalid)
        editor.onUnitsPerPackageChange("6")
        assertThat(editor.uiState.value.problems).isEmpty()

        editor.onUnitsPerPackageChange("1,5")
        editor.onSave()
        assertThat(editor.uiState.value.problems).containsOnly(ProductProblem.UnitsPerPackageInvalid)
        // The single unit sets the units, so what was said about them is old too.
        editor.onPackageTypeChange(PackageType.UNIT)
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
        editor.onPackageTypeChange(PackageType.BOX)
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
                    packageType = PackageType.BUNDLE,
                    unitsPerPackage = "6",
                ),
            )
        }
        editor.onNameChange("Suco de uva integral")
        editor.onSave()
        editor.uiState.first { it.finished }

        assertThat(products()).containsExactly(stored.copy(name = "Suco de uva integral", updatedAt = SessionFakes.NOW))
    }

    /** Written before #123, when a pair like this one was refused. The edit does not send it. */
    @Test
    fun anOldValueInTheUnusedColumnsDoesNotStopAnEdit() = runTest {
        phone.database.productDao().upsert(stored.copy(minStock = 30, targetStock = 12))
        val editor = editor(stored.id)
        editor.uiState.first { !it.loading }

        editor.onNameChange("Suco de uva integral")
        editor.onSave()
        editor.uiState.first { it.finished }

        assertThat(products()).containsExactly(stored.copy(name = "Suco de uva integral", updatedAt = SessionFakes.NOW))
        assertThat(phone.database.outboxDao().pending().single().payload).doesNotContain("Stock")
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
        editor.onPackageTypeChange(PackageType.BOX)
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
        editor.onPackageTypeChange(PackageType.BOX)
        editor.onUnitsPerPackageChange("6")
        store.data.value = null

        editor.onSave()
        val state = editor.uiState.first { !it.writing }

        assertThat(state.name).isEqualTo("Suco de uva")
        assertThat(state.finished).isFalse()
        assertThat(products()).isEmpty()
    }

    @Test
    fun aStoredSingleUnitOpensLockedAndCanBecomeABox() = runTest {
        phone.database.productDao().upsert(stored.copy(packageType = PackageType.UNIT, unitsPerPackage = 1))
        val editor = editor(stored.id)
        val opened = editor.uiState.first { !it.loading }
        assertThat(opened.packageType to opened.unitsPerPackage).isEqualTo(PackageType.UNIT to "1")
        assertThat(opened.unitsLocked).isTrue()

        editor.onPackageTypeChange(PackageType.BOX)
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
