package app.beverageinventory.ui.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlin.math.roundToInt
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * The button decision of DESIGN.md (#53): 48dp tall with 4dp corners
 * (`extraSmall`), in place of the M3 default of 40dp and full rounding.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeButtonsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun buttonsAre48dpTall() {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = false) {
                // Without the 48dp touch area, the bounds are the visible button.
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                    Column {
                        AppButton(onClick = {}, modifier = Modifier.testTag("main")) { Text("Entrar") }
                        AppOutlinedButton(onClick = {}, modifier = Modifier.testTag("outlined")) { Text("+1") }
                        AppTextButton(onClick = {}, modifier = Modifier.testTag("text")) { Text("Voltar") }
                    }
                }
            }
        }

        compose.onNodeWithTag("main").assertHeightIsEqualTo(48.dp)
        compose.onNodeWithTag("outlined").assertHeightIsEqualTo(48.dp)
        compose.onNodeWithTag("text").assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun theMainButtonHas4dpCorners() {
        var primary = 0
        lateinit var density: Density
        compose.setContent {
            BeverageInventoryTheme(darkTheme = false) {
                primary = MaterialTheme.colorScheme.primary.toArgb()
                density = LocalDensity.current
                AppButton(onClick = {}, modifier = Modifier.testTag("main").width(160.dp)) { Text("Entrar") }
            }
        }

        val image = compose.onNodeWithTag("main").captureToImage().toPixelMap()
        // 3dp in from a corner is inside a 4dp corner of a 48dp button, and
        // outside a fully rounded one or a 40dp one inside the 48dp touch area.
        val inset = with(density) { 3.dp.toPx() }.roundToInt()
        assertThat(image[inset, inset].toArgb()).isEqualTo(primary)
        assertThat(image[image.width - 1 - inset, image.height - 1 - inset].toArgb()).isEqualTo(primary)
    }
}
