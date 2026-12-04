package app.beverageinventory

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
    fun showsTheAppName() {
        compose.setContent {
            BeverageInventoryTheme(dynamicColor = false) {
                StartScreen()
            }
        }

        val appName = ApplicationProvider.getApplicationContext<Context>().getString(R.string.app_name)
        compose.onNodeWithText(appName).assertIsDisplayed()
    }
}
