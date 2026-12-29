package app.beverageinventory.shell

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.navigation.CountKey
import app.beverageinventory.navigation.DeviceQueueKey
import app.beverageinventory.navigation.HistoryKey
import app.beverageinventory.navigation.OrdersKey
import app.beverageinventory.navigation.StaffKey
import app.beverageinventory.navigation.SuppliersKey
import app.beverageinventory.navigation.ThemeKey
import app.beverageinventory.placeholder.ComingSoon
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The app once signed in: what each role finds in the tabs and in the account panel (#61). */
@RunWith(AndroidJUnit4::class)
class SignedInAppTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    @Test
    fun theManagerHasFourTabs() {
        show(isManager = true)

        assertThat(tabs()).containsExactly("Fornecedores", "Contar", "Pedidos", "Histórico")
    }

    @Test
    fun staffHasNoOrders() {
        show(isManager = false)

        assertThat(tabs()).containsExactly("Fornecedores", "Contar", "Histórico")
    }

    @Test
    fun aTapSelectsTheTab() {
        show(isManager = false)
        tab("Fornecedores").assertIsSelected()

        tab("Histórico").performClick()

        tab("Histórico").assertIsSelected()
        tab("Fornecedores").assertIsNotSelected()
    }

    @Test
    fun theAvatarOpensThePanelWithTheAccountAndTheSignOut() {
        show(isManager = false)
        compose.onNodeWithText("Conta").assertDoesNotExist()
        compose.onNodeWithText("Sair").assertDoesNotExist()

        openPanel()

        compose.onNodeWithText("Conta").assertIsDisplayed()
        compose.onNodeWithText("Sair").assertIsDisplayed()
    }

    @Test
    fun signOutClosesThePanelAndAsksForTheSignOut() {
        show(isManager = false)
        openPanel()

        compose.onNodeWithText("Sair").performClick()

        compose.onNodeWithText("Sair").assertDoesNotExist()
        assertThat(events).containsExactly("sign out")
    }

    @Test
    fun theManagersAccountHasTheUsernameTheRoleTheThemeAndTheStaff() {
        show(isManager = true)

        openAccount()

        compose.onNodeWithText(SessionFakes.USERNAME).assertIsDisplayed()
        compose.onNodeWithText("Gerente").assertIsDisplayed()
        compose.onNodeWithText("Tema").assertIsDisplayed()
        compose.onNodeWithText("Gerenciar equipe").assertIsDisplayed()
    }

    @Test
    fun theStaffsAccountHasNoStaffManagement() {
        show(isManager = false)

        openAccount()

        compose.onNodeWithText(SessionFakes.USERNAME).assertIsDisplayed()
        compose.onNodeWithText("Equipe").assertIsDisplayed()
        compose.onNodeWithText("Tema").assertIsDisplayed()
        compose.onNodeWithText("Gerenciar equipe").assertDoesNotExist()
    }

    @Test
    fun theAccountTakesThePlaceOfTheTabsAndBackReturnsToTheTab() {
        show(isManager = false)
        tab("Contar").performClick()

        openAccount()
        assertThat(tabs()).isEmpty()
        compose.onNodeWithContentDescription("Voltar").performClick()

        tab("Contar").assertIsSelected()
    }

    @Test
    fun theThemeAndTheStaffManagementOpenTheirScreens() {
        show(isManager = true)
        openAccount()

        for (entry in listOf("Tema", "Gerenciar equipe")) {
            compose.onNodeWithText(entry).performClick()
            compose.onNodeWithText("Em breve.").assertIsDisplayed()
            compose.onNodeWithText(entry).assertIsDisplayed()
            compose.onNodeWithContentDescription("Voltar").performClick()
            compose.onNodeWithText("Gerente").assertIsDisplayed()
        }
    }

    @Test
    fun theIndicatorSaysThatEverythingIsSynced() {
        show(isManager = false, sync = SyncIndicatorUiState.Synced)

        compose.onNodeWithText("Sincronizado").assertIsDisplayed()
    }

    @Test
    fun theIndicatorSaysHowManyItemsAreBeingSent() {
        show(isManager = false, sync = SyncIndicatorUiState.Sending(items = 3))

        compose.onNodeWithText("Enviando 3…").assertIsDisplayed()
    }

    @Test
    fun theIndicatorSaysHowManyItemsWaitOffline() {
        show(isManager = false, sync = SyncIndicatorUiState.Offline(queued = 2))

        compose.onNodeWithText("Offline · 2 na fila").assertIsDisplayed()
    }

    /** Without "Offline": the phone may well have a connection. */
    @Test
    fun theIndicatorSaysHowManyItemsWaitForTheManager() {
        show(isManager = false, sync = SyncIndicatorUiState.WaitingForManager(items = 2))

        compose.onNodeWithText("2 na fila").assertIsDisplayed()
    }

    /** The pull is stuck (#62): it does not say "Sincronizado", and still opens the queue. */
    @Test
    fun theIndicatorSaysThatThePhoneIsNotReceivingChanges() {
        show(isManager = false, sync = SyncIndicatorUiState.NotReceiving)

        compose.onNodeWithText("Sem receber alterações").performClick()

        compose.onNodeWithText("Fila deste aparelho").assertIsDisplayed()
    }

    @Test
    fun theIndicatorShowsOnEveryTabAndOpensTheQueue() {
        show(isManager = false, sync = SyncIndicatorUiState.Offline(queued = 1))
        tab("Histórico").performClick()

        compose.onNodeWithText("Offline · 1 na fila").performClick()

        compose.onNodeWithText("Fila deste aparelho").assertIsDisplayed()
        compose.onNodeWithContentDescription("Voltar").performClick()
        tab("Histórico").assertIsSelected()
    }

    /** The bar changes at once, so the second tap lands on what took the place of the arrow. */
    @Test
    fun aDoubleTapOnBackDoesNotOpenTheQueue() {
        show(isManager = false)
        openAccount()

        doubleTapBack()

        tab("Fornecedores").assertIsSelected()
    }

    @Test
    fun aDoubleTapOnBackClosesOneScreenOnly() {
        show(isManager = false)
        openAccount()
        compose.onNodeWithText("Tema").performClick()

        doubleTapBack()

        compose.onNodeWithText(SessionFakes.USERNAME).assertIsDisplayed()
    }

    @Test
    fun theIndicatorTellsAScreenReaderWhatItOpens() {
        show(isManager = false)

        val click = compose.onNodeWithText("Sincronizado").fetchSemanticsNode().config[SemanticsActions.OnClick]
        assertThat(click.label).isEqualTo("Ver a fila deste aparelho")
    }

    private fun doubleTapBack() {
        val arrow = compose.onNodeWithContentDescription("Voltar").fetchSemanticsNode().boundsInRoot.center
        compose.mainClock.autoAdvance = false
        repeat(2) {
            compose.onRoot().performTouchInput { click(arrow) }
            repeat(3) { compose.mainClock.advanceTimeByFrame() }
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    private fun openPanel() = compose.onNodeWithContentDescription("Painel da conta").performClick()

    private fun openAccount() {
        openPanel()
        compose.onNodeWithText("Conta").performClick()
    }

    private fun tabs(): List<String> = compose.onAllNodes(isTab).fetchSemanticsNodes()
        .map { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString() }

    private fun tab(label: String) = compose.onNode(isTab and hasText(label))

    private fun show(isManager: Boolean, sync: SyncIndicatorUiState = SyncIndicatorUiState.Synced) = compose.setContent {
        BeverageInventoryTheme {
            SignedInApp(
                username = SessionFakes.USERNAME,
                isManager = isManager,
                sync = sync,
                onSignOut = { events += "sign out" },
                dataEntries = {
                    entry<SuppliersKey> { ComingSoon() }
                    entry<CountKey> { ComingSoon() }
                    entry<OrdersKey> { ComingSoon() }
                    entry<HistoryKey> { ComingSoon() }
                    entry<DeviceQueueKey> { ComingSoon() }
                    entry<StaffKey> { ComingSoon() }
                    entry<ThemeKey> { ComingSoon() }
                },
            )
        }
    }

    private companion object {
        val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    }
}
