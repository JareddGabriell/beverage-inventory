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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.isGreaterThan
import assertk.assertions.isLessThanOrEqualTo
import java.util.UUID
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The keyboard (IME) covers neither the message being edited nor the buttons below it. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class SupplierOrderImeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var keyboardTop = 0.dp

    @Before
    fun showAnOrder() {
        val lines = List(4) { OrderLine(UUID.randomUUID(), "Suco $it", countedUnits = 7, target = 24, unitsPerPackage = 6, packages = 3) }
        val order = SupplierOrderUiState("Aurora", whatsapp = null, lines, message = "Olá!\n• Suco: 18 un\nObrigado!")
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            BeverageInventoryTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    Box(Modifier.padding(padding)) {
                        SupplierOrderScreen(order, SupplierOrderActions())
                    }
                }
            }
        }
        // Read now: the cursor of a focused field is a second root.
        keyboardTop = compose.onRoot().getBoundsInRoot().bottom - KEYBOARD_HEIGHT
    }

    @Test
    fun theMessageBeingEditedScrollsAboveTheKeyboard() {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasSetTextAction())
        compose.onNode(hasSetTextAction()).performClick()
        assertThat(compose.onNode(isFocused()).getBoundsInRoot().bottom.value).isGreaterThan(keyboardTop.value)

        openTheKeyboard()

        assertThat(compose.onNode(isFocused()).getBoundsInRoot().bottom.value).isLessThanOrEqualTo(keyboardTop.value + 1)
    }

    @Test
    fun theKeyboardDoesNotCoverTheButtons() {
        openTheKeyboard()

        for (button in listOf("Enviar no WhatsApp", "Copiar mensagem")) {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(button))
            assertThat(compose.onNodeWithText(button).getBoundsInRoot().bottom.value).isLessThanOrEqualTo(keyboardTop.value + 1)
        }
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
    }
}
