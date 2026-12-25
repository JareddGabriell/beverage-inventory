package app.beverageinventory.queue

import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The queue of this device in light and dark, with long pt-BR texts (Roborazzi, #62). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class DeviceQueueScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun queue() = capture(darkTheme = false, full)

    @Test
    fun queueDark() = capture(darkTheme = true, full)

    /** The narrowest phone in use, with the largest text most people choose. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi", fontScale = 1.3f)
    fun queueNarrowWithLargeText() = capture(darkTheme = false, full)

    @Test
    fun emptyAndNotReceiving() = capture(darkTheme = false, DeviceQueueUiState(pending = emptyList(), notReceivingSince = AT))

    @Test
    fun emptyAndNotReceivingDark() =
        capture(darkTheme = true, DeviceQueueUiState(pending = emptyList(), notReceivingSince = AT))

    private fun capture(darkTheme: Boolean, state: DeviceQueueUiState) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme) { Surface { DeviceQueueScreen(state) } } }
        compose.onRoot().captureRoboImage()
    }

    /** Invented data (security.md). */
    private companion object {
        const val AT = "24/12/2026 18:45"
        const val LONG_SUPPLIER = "Distribuidora de Bebidas e Refrigerantes Irmãos Conceição da Chapada"
        const val LONG_AUTHOR = "Maria Aparecida dos Santos Albuquerque"

        val full = DeviceQueueUiState(
            pending = listOf(
                QueueItem(1, QueueItemKind.Count, LONG_SUPPLIER, LONG_AUTHOR, AT),
                QueueItem(2, QueueItemKind.Count, name = null, author = null, time = AT),
            ),
            rejected = listOf(
                QueueItem(3, QueueItemKind.Product, "Refrigerante de guaraná zero açúcar, lata de 350 ml", "Ana Souza", AT, "MIN_STOCK_ABOVE_TARGET"),
                QueueItem(4, QueueItemKind.SupplierDeletion, "Empório São João", "Ana Souza", AT, "STAFF_CANNOT_EDIT_CATALOG"),
            ),
            notReceivingSince = AT,
        )
    }
}
