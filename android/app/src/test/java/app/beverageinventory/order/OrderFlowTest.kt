package app.beverageinventory.order

import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.getSystemService
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.local.inMemoryDatabase
import app.beverageinventory.data.session.AuthApi
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.settings.InMemorySettings
import app.beverageinventory.data.settings.SettingsDataStoreModule
import app.beverageinventory.di.ClockModule
import app.beverageinventory.domain.PackageType
import app.beverageinventory.testing.MovableClock
import assertk.assertThat
import assertk.assertions.isEqualTo
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** An order from a count in the real MainActivity and Hilt graph, offline (#121). */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, ClockModule::class, SettingsDataStoreModule::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp")
@RunWith(AndroidJUnit4::class)
class OrderFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @BindValue
    val settings: DataStore<Preferences> = InMemorySettings()

    private val time = MovableClock(SessionFakes.NOW)

    @BindValue
    val clock: Clock = time

    @BindValue
    val api: AuthApi = FakeAuthApi()

    @BindValue
    val store: DataStore<Session?> = InMemoryStore(SessionFakes.session(role = "manager"))

    @BindValue
    val database: AppDatabase = inMemoryDatabase()

    private val aurora = aSupplier(name = "Aurora").copy(whatsapp = "5511900000000")
    private val boreal = aSupplier(name = "Boreal").copy(whatsapp = null)

    /** Bundles of 6 units. */
    private val juice = aProduct(aurora.id, name = "Suco de uva")
    private val wine = aProduct(boreal.id, name = "Vinho").copy(packageType = PackageType.UNIT, unitsPerPackage = 1)

    @Before
    fun storeACountOfAnotherPhone() = runTest {
        listOf(aurora, boreal).forEach { database.supplierDao().upsert(it) }
        listOf(juice, wine).forEach { database.productDao().upsert(it) }
        val count = aCount()
        val items = listOf(anItem(count.id, juice.id, quantity = 7), anItem(count.id, wine.id, quantity = 3))
        database.countDao().insertIfAbsent(count, items)
    }

    @After
    fun closeDatabase() = database.close()

    @Test
    fun theManagerSendsTheOrderToTwoSuppliersInARow() {
        reviewAnOrder()

        send("Aurora")
        assertStartedWhatsApp(path = "/5511900000000", line = "• Suco de uva: 2 fardos (12 un)")
        comeBack()
        compose.onAllNodesWithText("Já aberto no WhatsApp").assertCountEquals(1)

        send("Boreal")
        assertStartedWhatsApp(path = "/", line = "• Vinho: 5 un")
        comeBack()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Vinho", substring = true))
        compose.onAllNodesWithText("Já aberto no WhatsApp").assertCountEquals(2)
    }

    @Test
    fun theMessagesOfTwoSuppliersAreCopiedInARow() {
        reviewAnOrder()
        compose.onNode(hasSetTextAction() and hasText("Suco", substring = true)).performTextReplacement("Bom dia! 12 sucos.")

        buttonOf("Aurora", "Copiar mensagem").performScrollTo().performClick()
        compose.waitForIdle()
        assertThat(copied()).isEqualTo("Bom dia! 12 sucos.")

        buttonOf("Boreal", "Copiar mensagem").performScrollTo().performClick()
        compose.waitForIdle()
        assertThat(copied()).isEqualTo(message("• Vinho: 5 un"))
    }

    /** Back goes one step at a time, and the order ends with the screen. */
    @Test
    fun backFromTheReviewReturnsToWhatWasTypedAndThenAsksBeforeTheOrderIsLost() {
        reviewAnOrder()

        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Revisar pedido")
        compose.onNode(hasSetTextAction() and hasText("Fardos") and hasText("2")).assertIsDisplayed()

        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Descartar este pedido?")
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNode(hasSetTextAction() and hasText("Fardos") and hasText("2")).assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("Descartar este pedido?")
        compose.onNodeWithText("Descartar").performClick()
        waitFor("Toque na contagem")
        compose.onNode(ordersTab).assertIsSelected()
        compose.onNodeWithText("14/03/2026 12:00").performClick()
        waitFor("Revisar pedido")
        compose.onNode(hasSetTextAction() and hasText("Fardos") and hasText("2")).assertDoesNotExist()

        // Nothing is typed in the new order, so there is nothing to ask about.
        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Toque na contagem")
        compose.onNodeWithText("Descartar este pedido?").assertDoesNotExist()
    }

    @Test
    fun anOrderChangedAfterItWentToWhatsAppSaysSo() {
        reviewAnOrder()
        send("Aurora")
        comeBack()

        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Revisar pedido")
        compose.onNode(hasSetTextAction() and hasText("Fardos")).performTextReplacement("3")
        compose.onNodeWithText("Revisar pedido").performClick()

        waitFor("O pedido mudou depois disso.")
    }

    /** Android can end the process while WhatsApp is open. */
    @Test
    fun theOrderIsStillThereWhenAndroidEndedTheProcess() {
        reviewAnOrder()
        send("Aurora")

        // Without its ViewModels, the new activity has only the saved state, as in a new process.
        compose.activityRule.scenario.onActivity { it.viewModelStore.clear() }
        compose.activityRule.scenario.recreate()

        waitFor("Suco de uva: 2 fardos (12 un)")
        compose.onNodeWithText("Já aberto no WhatsApp").assertIsDisplayed()
        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Revisar pedido")
        compose.onNode(hasSetTextAction() and hasText("Unidades") and hasText("5")).assertIsDisplayed()
    }

    @Test
    fun aPhoneWithoutAnAppForTheLinkSaysSo() {
        shadowOf(compose.activity.application).checkActivities(true)
        reviewAnOrder()

        send("Aurora")

        waitFor("Não foi possível abrir o WhatsApp")
        compose.onNodeWithText("Já aberto no WhatsApp").assertDoesNotExist()
    }

    /** The phone can stay on the order overnight: what the manager reads is what goes. */
    @Test
    fun theMessagesHaveTheDateOfTheDayTheManagerComesBack() {
        reviewAnOrder()
        waitFor("(14/03/2026)")
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        time.advance(Duration.ofDays(1))

        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        waitFor("(15/03/2026)")
    }

    /** 2 bundles of juice from Aurora and 5 units of wine from Boreal. */
    private fun reviewAnOrder() {
        compose.waitUntil(timeoutMillis = 5_000) { compose.onAllNodes(ordersTab).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(ordersTab).performClick()
        waitFor("14/03/2026 12:00")
        compose.onNodeWithText("14/03/2026 12:00").performClick()
        waitFor("Revisar pedido")
        compose.onNode(hasSetTextAction() and hasText("Fardos")).performTextInput("2")
        compose.onNode(hasSetTextAction() and hasText("Unidades")).performTextInput("5")
        compose.onNodeWithText("Revisar pedido").performClick()
        waitFor("Enviar no WhatsApp")
    }

    /** The button of a supplier. Both suppliers fit in the list, by name. */
    private fun buttonOf(supplier: String, button: String): SemanticsNodeInteraction {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(supplier))
        val buttons = compose.onAllNodesWithText(button)
        return if (supplier == "Aurora") buttons.onFirst() else buttons.onLast()
    }

    private fun send(supplier: String) {
        buttonOf(supplier, "Enviar no WhatsApp").performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun assertStartedWhatsApp(path: String, line: String) {
        val intent = shadowOf(compose.activity).nextStartedActivity
        assertThat(intent.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(intent.data?.host to intent.data?.path).isEqualTo("wa.me" to path)
        assertThat(intent.data?.getQueryParameter("text")).isEqualTo(message(line))
    }

    /** WhatsApp covers the app, and the manager returns from it. */
    private fun comeBack() {
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
    }

    private fun copied(): String? =
        compose.activity.getSystemService<ClipboardManager>()?.primaryClip?.getItemAt(0)?.text?.toString()

    private fun message(line: String) = "Olá! Segue o pedido de bebidas do restaurante (14/03/2026):\n$line\nObrigado!"

    /** Room answers on its own thread, so the screen changes a moment after the tap. */
    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private companion object {
        val ordersTab = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and hasText("Pedidos")
    }
}
