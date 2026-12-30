package app.beverageinventory.count

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Dp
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The keyboard (IME) covers neither the field being typed in nor the button at the end of the list. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class CountImeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var keyboardTop = 0.dp

    @Before
    fun showALongCount() {
        val items = List(12) { CountItem(UUID.randomUUID(), "Suco $it", null, PackageType.BUNDLE, unitsPerPackage = 6, units = "7") }
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            BeverageInventoryTheme {
                // The bar over the tabs takes its height from the list too.
                Scaffold(modifier = Modifier.fillMaxSize(), topBar = { Spacer(Modifier.height(64.dp)) }) { padding ->
                    Box(Modifier.padding(padding)) {
                        CountScreen(CountUiState(loaded = true, items = items, startedAt = "14/03/2026 12:00"), CountActions())
                    }
                }
            }
        }
        // Read now: the cursor of a focused field is a second root.
        keyboardTop = compose.onRoot().getBoundsInRoot().bottom - KEYBOARD_HEIGHT
    }

    @Test
    fun theFieldBeingTypedInScrollsAboveTheKeyboard() {
        val fields = compose.onAllNodes(hasSetTextAction() and hasText("Unidades"))
        // One where the keyboard comes up. The list also composes items below the screen, which have no bounds.
        val covered = fields.fetchSemanticsNodes().indices.last { fields[it].getBoundsInRoot().bottom > keyboardTop }
        fields[covered].performClick()
        assertThat(compose.onNode(isFocused()).getBoundsInRoot().bottom.value).isGreaterThan(keyboardTop.value)

        openTheKeyboard()

        assertThat(compose.onNode(isFocused()).getBoundsInRoot().bottom.value).isLessThanOrEqualTo(keyboardTop.value + 1)
    }

    @Test
    fun theKeyboardDoesNotCoverTheButton() {
        openTheKeyboard()

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Finalizar contagem"))

        assertThat(compose.onNodeWithText("Finalizar contagem").getBoundsInRoot().bottom.value)
            .isLessThanOrEqualTo(keyboardTop.value + 1)
    }

    /** The keyboard leaves a phone on its side little more than the height of one field. */
    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun onAPhoneOnItsSideTheWholeFieldStaysAboveTheKeyboard() {
        // Read now, as in the setup.
        val height = compose.onRoot().getBoundsInRoot().bottom - SIDE_KEYBOARD_TOP
        val units = compose.onAllNodes(hasSetTextAction() and hasText("Unidades")).onFirst()
        units.performClick()

        openTheKeyboard(height)

        val field = compose.onNode(isFocused() and hasSetTextAction())
        val bounds = field.getBoundsInRoot()
        assertThat(bounds.bottom.value).isLessThanOrEqualTo(SIDE_KEYBOARD_TOP.value + 1)
        // Its bounds are cut to what shows: the search above it must not take its place.
        assertThat((bounds.bottom - bounds.top).value).isGreaterThan(55f)
    }

    @Test
    fun theKeyboardOfTheSearchLeavesRoomForItsResult() {
        compose.onNode(hasSetTextAction() and hasText("Buscar produto")).performClick()

        openTheKeyboard()

        assertThat(compose.onNode(isFocused()).getBoundsInRoot().bottom.value).isLessThanOrEqualTo(keyboardTop.value + 1)
        val firstUnits = compose.onAllNodes(hasSetTextAction() and hasText("Unidades")).onFirst()
        assertThat(firstUnits.getBoundsInRoot().bottom.value).isLessThanOrEqualTo(keyboardTop.value + 1)
    }

    private fun openTheKeyboard(height: Dp = KEYBOARD_HEIGHT) {
        compose.runOnUiThread {
            val decor = compose.activity.window.decorView
            val pixels = (height.value * decor.resources.displayMetrics.density).toInt()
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

        /** With the bar of 64dp, it leaves the list 106dp. */
        val SIDE_KEYBOARD_TOP = 170.dp
    }
}
