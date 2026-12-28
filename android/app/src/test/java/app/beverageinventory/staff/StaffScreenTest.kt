package app.beverageinventory.staff

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.staff.FakeStaffApi
import app.beverageinventory.data.staff.StaffError
import app.beverageinventory.data.staff.StaffMember
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The staff management screen: its pt-BR texts and what each tap asks for (#68). */
@RunWith(AndroidJUnit4::class)
class StaffScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    @Test
    fun eachMemberShowsTheUsernameAndWhetherTheAccessIsActive() {
        show(loaded)

        compose.onNodeWithText("Bruno Lima").assertIsDisplayed()
        compose.onNodeWithText("bruno.lima · Acesso ativo").assertIsDisplayed()
        compose.onNodeWithText("Carla Dias").assertIsDisplayed()
        compose.onNodeWithText("carla.dias · Acesso desativado").assertIsDisplayed()
    }

    @Test
    fun aListWithNobodySaysHowToInvite() {
        show(StaffUiState(members = emptyList()))

        compose.onNodeWithText("Ninguém na equipe ainda. Toque em “Novo convite” para chamar a primeira pessoa.")
            .assertIsDisplayed()
    }

    @Test
    fun withoutAConnectionTheScreenSaysSoAndOffersARetry() {
        show(StaffUiState(error = StaffError.NoConnection))

        compose.onNodeWithText("Sem conexão. Para gerenciar a equipe, este aparelho precisa de internet.").assertIsDisplayed()
        compose.onNodeWithText("Novo convite").assertDoesNotExist()
        compose.onNodeWithText("Tentar de novo").performClick()

        assertThat(events).containsExactly("retry")
    }

    @Test
    fun theFirstListShowsItsProgressAlone() {
        show(StaffUiState(busy = true))

        compose.onNode(isProgress).assertIsDisplayed()
        compose.onNodeWithText("Tentar de novo").assertDoesNotExist()
    }

    @Test
    fun aRequestShowsItsProgressAndHoldsTheMenus() {
        show(loaded.copy(busy = true))

        compose.onNode(isProgress).assertIsDisplayed()
        compose.onNodeWithContentDescription("Opções de Bruno Lima").assertIsNotEnabled()
    }

    @Test
    fun aFailedActionShowsItsErrorOverTheList() {
        show(loaded.copy(error = StaffError.MemberInactive))

        compose.onNodeWithText("O acesso desta pessoa já foi desativado em outro aparelho.").assertIsDisplayed()
        compose.onNodeWithText("Bruno Lima").assertIsDisplayed()
    }

    @Test
    fun theMenuOfAnActiveMemberResetsThePasswordOrDeactivates() {
        show(loaded)

        openMenu()
        compose.onNodeWithText("Convite para nova senha").performClick()
        compose.onNodeWithText("Desativar acesso").assertDoesNotExist()
        openMenu()
        compose.onNodeWithText("Desativar acesso").performClick()

        assertThat(events).containsExactly("invite Bruno Lima", "deactivate Bruno Lima")
    }

    @Test
    fun anInactiveMemberHasNoMenu() {
        show(loaded)

        compose.onNodeWithText("Carla Dias").assertIsDisplayed()
        compose.onNodeWithContentDescription("Opções de Carla Dias").assertDoesNotExist()
    }

    @Test
    fun aDeactivationIsConfirmedOrCancelled() {
        show(loaded.copy(toDeactivate = bruno))

        compose.onNodeWithText("Desativar o acesso de Bruno Lima?").assertIsDisplayed()
        compose.onNodeWithText("Não dá para reativar", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Desativar").performClick()

        assertThat(events).containsExactly("dismiss", "confirm")
    }

    @Test
    fun theButtonInvitesSomeoneNew() {
        show(loaded)

        compose.onNodeWithText("Novo convite").performClick()

        assertThat(events).containsExactly("invite null")
    }

    @Test
    fun anInviteShowsItsCodeAndExpiryToShareOrClose() {
        show(loaded.copy(invite = InviteToShare(FakeStaffApi.CODE, "17/03/2026 09:00")))

        compose.onNodeWithText("Convite para a equipe").assertIsDisplayed()
        compose.onNodeWithText("ABCD-EFGH-IJKL").assertIsDisplayed()
        compose.onNodeWithText("Vale até 17/03/2026 09:00", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Compartilhar").performClick()
        compose.onNodeWithText("Fechar").performClick()

        assertThat(events).containsExactly("share ABCD-EFGH-IJKL", "close")
    }

    @Test
    fun aResetInviteSaysWhoseItIs() {
        show(loaded.copy(invite = InviteToShare(FakeStaffApi.CODE, "17/03/2026 09:00", bruno)))

        compose.onNodeWithText("Convite para nova senha").assertIsDisplayed()
        compose.onNodeWithText("Para Bruno Lima (bruno.lima).", substring = true).assertIsDisplayed()
    }

    private fun openMenu() = compose.onNodeWithContentDescription("Opções de Bruno Lima").performClick()

    private fun show(state: StaffUiState) = compose.setContent {
        BeverageInventoryTheme {
            StaffScreen(
                state,
                StaffActions(
                    onRetry = { events += "retry" },
                    onDeactivate = { events += "deactivate ${it.name}" },
                    onConfirmDeactivation = { events += "confirm" },
                    onDismissDeactivation = { events += "dismiss" },
                    onInvite = { events += "invite ${it?.name}" },
                    onShareInvite = { events += "share ${it.code}" },
                    onCloseInvite = { events += "close" },
                ),
            )
        }
    }

    private companion object {
        val isProgress = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        val bruno = with(FakeStaffApi.bruno) { StaffMember(id, name, username, active) }
        val carla = with(FakeStaffApi.carla) { StaffMember(id, name, username, active) }
        val loaded = StaffUiState(members = listOf(bruno, carla))
    }
}
