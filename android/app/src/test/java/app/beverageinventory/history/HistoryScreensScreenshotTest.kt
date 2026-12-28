package app.beverageinventory.history

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.sync.SendStatus
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The history and a count of it in light and dark, with long pt-BR texts (Roborazzi, #66). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class HistoryScreensScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun history() = capture(darkTheme = false) { CountHistoryScreen(history, onOpen = {}) }

    @Test
    fun historyDark() = capture(darkTheme = true) { CountHistoryScreen(history, onOpen = {}) }

    @Test
    fun noCounts() = capture(darkTheme = false) { CountHistoryScreen(CountHistoryUiState(emptyList()), onOpen = {}) }

    @Test
    fun sentCount() = capture(darkTheme = false) { Detail(SendStatus.Sent) }

    @Test
    fun sentCountDark() = capture(darkTheme = true) { Detail(SendStatus.Sent) }

    @Test
    fun pendingCount() = capture(darkTheme = false) { Detail(SendStatus.Pending) }

    @Test
    fun pendingCountDark() = capture(darkTheme = true) { Detail(SendStatus.Pending) }

    @Test
    fun rejectedCount() = capture(darkTheme = false) { Detail(rejected) }

    @Test
    fun rejectedCountDark() = capture(darkTheme = true) { Detail(rejected) }

    /** The narrowest phone in use, with the largest text most people choose. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi", fontScale = 1.3f)
    fun historyNarrowWithLargeText() = capture(darkTheme = false) { CountHistoryScreen(history, onOpen = {}) }

    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi", fontScale = 1.3f)
    fun rejectedCountNarrowWithLargeText() = capture(darkTheme = false) { Detail(rejected) }

    @Composable
    private fun Detail(status: SendStatus) =
        CountDetailScreen(CountDetailUiState(CountDetail(LONG_SUPPLIER, LONG_AUTHOR, AT, status, products)))

    private fun capture(darkTheme: Boolean, content: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme) { Surface { content() } } }
        compose.onRoot().captureRoboImage()
    }

    /** Invented data (security.md). */
    private companion object {
        const val AT = "28/12/2026 18:45"
        const val LONG_SUPPLIER = "Distribuidora de Bebidas e Refrigerantes Irmãos Conceição da Chapada"
        const val LONG_AUTHOR = "Maria Aparecida dos Santos Albuquerque"

        val rejected = SendStatus.Rejected("PRODUCT_OF_ANOTHER_SUPPLIER")

        val history = CountHistoryUiState(
            listOf(
                HistoryItem(UUID(0, 1), LONG_SUPPLIER, LONG_AUTHOR, AT, itemCount = 12, hasNotes = true),
                HistoryItem(UUID(0, 2), "Empório São João", "Ana Souza", "27/12/2026 09:10", itemCount = 1, hasNotes = false),
                HistoryItem(UUID(0, 3), supplier = null, author = null, "26/12/2026 22:05", itemCount = 4, hasNotes = false),
            ),
        )

        val products = listOf(
            CountedProduct(UUID(0, 1), "Água com gás", units = 0, note = null),
            CountedProduct(
                UUID(0, 2),
                "Refrigerante de guaraná zero açúcar, lata de 350 ml",
                units = 1248,
                note = "Duas caixas estavam abertas no fundo da câmara fria, e contei as latas uma a uma.",
            ),
            CountedProduct(UUID(0, 3), name = null, units = 7, note = "2 trincadas"),
        )
    }
}
