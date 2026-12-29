package app.beverageinventory.order

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.domain.PackageType
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.isGreaterThan
import assertk.assertions.isLessThanOrEqualTo
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The keyboard (IME) covers neither the field being typed in nor the buttons, in both steps of an order. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class OrderImeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var keyboardTop = 0.dp

    private fun show(state: OrderUiState) {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            BeverageInventoryTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    Box(Modifier.padding(padding)) {
                        OrderScreen(state, OrderActions())
                    }
                }
            }
        }
        // Read now: the cursor of a focused field is a second root.
        keyboardTop = compose.onRoot().getBoundsInRoot().bottom - KEYBOARD_HEIGHT
    }

    @Test
    fun thePackagesBeingTypedScrollAboveTheKeyboard() {
        show(products)
        val fields = compose.onAllNodes(hasSetTextAction())
        // One where the keyboard comes up. The list also composes items below the screen, which have no bounds.
        val covered = fields.fetchSemanticsNodes().indices.last { fields[it].getBoundsInRoot().bottom > keyboardTop }
        fields[covered].performClick()

        assertTheFocusedFieldEndsAboveTheKeyboard()
    }

    @Test
    fun theKeyboardDoesNotCoverTheButtonOfTheReview() {
        show(products)
        openTheKeyboard()

        assertAboveTheKeyboard("Revisar pedido")
    }

    @Test
    fun theMessageBeingEditedScrollsAboveTheKeyboard() {
        show(review)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Boreal"))
        compose.onAllNodes(hasSetTextAction()).onLast().performClick()

        assertTheFocusedFieldEndsAboveTheKeyboard()
    }

    @Test
    fun theKeyboardDoesNotCoverTheButtonsOfAMessage() {
        show(review.copy(messages = review.messages.takeLast(1)))
        openTheKeyboard()

        compose.onNodeWithText("Copiar mensagem").performScrollTo()

        for (button in listOf("Enviar no WhatsApp", "Copiar mensagem")) {
            assertThat(compose.onNodeWithText(button).getBoundsInRoot().bottom.value).isLessThanOrEqualTo(keyboardTop.value + 1)
        }
    }

    private fun assertTheFocusedFieldEndsAboveTheKeyboard() {
        assertThat(compose.onNode(isFocused()).getBoundsInRoot().bottom.value).isGreaterThan(keyboardTop.value)

        openTheKeyboard()

        assertThat(compose.onNode(isFocused()).getBoundsInRoot().bottom.value).isLessThanOrEqualTo(keyboardTop.value + 1)
    }

    private fun assertAboveTheKeyboard(button: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(button))
        assertThat(compose.onNodeWithText(button).getBoundsInRoot().bottom.value).isLessThanOrEqualTo(keyboardTop.value + 1)
    }

    private fun openTheKeyboard() {
        compose.runOnUiThread {
            val decor = compose.activity.window.decorView
            val pixels = (KEYBOARD_HEIGHT.value * decor.resources.displayMetrics.density).toInt()
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, pixels))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(decor, insets)
        }
        compose.waitForIdle()
    }

    private companion object {
        /** Half the screen. */
        val KEYBOARD_HEIGHT = 440.dp

        val products = OrderUiState(
            loaded = true,
            lines = List(12) { OrderLine(UUID.randomUUID(), "Suco $it", "Aurora", SoldAs(PackageType.BUNDLE, 6), countedUnits = 7) },
        )
        val review = OrderUiState(
            loaded = true,
            reviewing = true,
            messages = listOf("Aurora", "Boreal").map {
                SupplierMessage(UUID.randomUUID(), it, whatsapp = null, "Olá!\n• Suco: 3 fardos (18 un)\nObrigado!")
            },
        )
    }
}
