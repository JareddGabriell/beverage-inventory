package app.beverageinventory.order

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Pedidos tab: the suppliers with something to order (#67). */
@RunWith(AndroidJUnit4::class)
class OrdersScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<UUID>()

    @Test
    fun eachSupplierShowsHowManyProductsToOrderAndATapOpensIt() {
        val aurora = OrderSummary(UUID.randomUUID(), "Aurora", products = 1)
        val boreal = OrderSummary(UUID.randomUUID(), "Boreal", products = 3)
        show(OrdersUiState(listOf(aurora, boreal)))

        compose.onNodeWithText("1 produto").assertIsDisplayed()
        compose.onNodeWithText("3 produtos").assertIsDisplayed()
        compose.onNodeWithText("Boreal").performClick()

        assertThat(opened).containsExactly(boreal.supplierId)
    }

    @Test
    fun withNothingToOrderItSaysWhenAProductEnters() {
        show(OrdersUiState(emptyList()))

        compose.onNodeWithText("Nada para pedir.", substring = true).assertIsDisplayed()
    }

    /** It would flash on every opening of the tab. */
    @Test
    fun ordersStillBeingReadDoNotSayThatThereIsNothing() {
        show(OrdersUiState())

        compose.onNodeWithText("Nada para pedir.", substring = true).assertDoesNotExist()
    }

    private fun show(state: OrdersUiState) =
        compose.setContent { BeverageInventoryTheme { OrdersScreen(state, onOpen = { opened += it }) } }
}
