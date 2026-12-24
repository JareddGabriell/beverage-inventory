package app.beverageinventory

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** UI layer: Compose UI Test on Robolectric, no emulator. */
@RunWith(AndroidJUnit4::class)
class StartScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun greetsTheSignedInUserByName() {
        compose.setContent {
            BeverageInventoryTheme {
                StartScreen(name = SessionFakes.NAME, onSignOut = {})
            }
        }

        compose.onNodeWithText("Olá, ${SessionFakes.NAME}").assertIsDisplayed()
    }
}
