package app.beverageinventory.history

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.isLessThanOrEqualTo
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The keyboard (IME) covers neither the edit of a report nor the products to add to it (#135). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class HistoryImeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val editing = CountEditUiState(loaded = true, product = "Suco de uva", current = 7, units = "1,5", refused = true)

    @Test
    fun theKeyboardDoesNotCoverTheSaveOfAnEdit() {
        val keyboardTop = show(KEYBOARD_HEIGHT) { CountEditScreen(editing, onUnitsChange = {}, onSave = {}) }

        val save = compose.onNodeWithText("Salvar").performScrollTo().getBoundsInRoot()

        assertThat(save.bottom.value).isLessThanOrEqualTo(keyboardTop.value + 1)
    }

    /** The keyboard leaves a phone on its side little more than the height of one field. */
    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun onAPhoneOnItsSideTheFieldAndTheSaveCanBothBeReached() {
        val keyboardTop = show(SIDE_KEYBOARD_HEIGHT) { CountEditScreen(editing, onUnitsChange = {}, onSave = {}) }
        compose.onNode(hasSetTextAction()).performScrollTo().performClick()
        assertThat(compose.onNode(isFocused()).getBoundsInRoot().bottom.value).isLessThanOrEqualTo(keyboardTop.value + 1)

        val save = compose.onNodeWithText("Salvar").performScrollTo().getBoundsInRoot()

        assertThat(save.bottom.value).isLessThanOrEqualTo(keyboardTop.value + 1)
    }

    @Test
    fun theKeyboardDoesNotCoverTheLastProductToAdd() {
        val products = List(30) { LeftOutProduct(UUID.randomUUID(), "Suco $it", "Aurora") }
        val keyboardTop = show(KEYBOARD_HEIGHT) { AddProductScreen(AddProductUiState(products), onSearchChange = {}, onPick = {}) }

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Suco 29"))

        assertThat(compose.onNodeWithText("Suco 29").getBoundsInRoot().bottom.value)
            .isLessThanOrEqualTo(keyboardTop.value + 1)
    }

    /** Shows [content] under a bar, opens a keyboard and returns where it starts. */
    private fun show(keyboard: Dp, content: @Composable () -> Unit): Dp {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            BeverageInventoryTheme {
                Scaffold(modifier = Modifier.fillMaxSize(), topBar = { Spacer(Modifier.height(64.dp)) }) { padding ->
                    Box(Modifier.padding(padding)) { content() }
                }
            }
        }
        val top = compose.onRoot().getBoundsInRoot().bottom - keyboard
        compose.runOnUiThread {
            val decor = compose.activity.window.decorView
            val pixels = (keyboard.value * decor.resources.displayMetrics.density).toInt()
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, pixels))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(decor, insets)
        }
        compose.waitForIdle()
        return top
    }

    private companion object {
        /** Half the screen. */
        val KEYBOARD_HEIGHT = 440.dp
        val SIDE_KEYBOARD_HEIGHT = 240.dp
    }
}
