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

    // What the author and the manager see (#135).

    @Test
    fun editedReport() = capture(darkTheme = false) { EditedReport() }

    @Test
    fun editedReportDark() = capture(darkTheme = true) { EditedReport() }

    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi", fontScale = 1.3f)
    fun editedReportNarrowWithLargeText() = capture(darkTheme = false) { EditedReport() }

    @Test
    fun edit() = capture(darkTheme = false) { Edit(editing) }

    @Test
    fun editDark() = capture(darkTheme = true) { Edit(editing) }

    @Test
    fun editRefused() = capture(darkTheme = false) { Edit(editing.copy(units = "1,5", refused = true)) }

    @Test
    fun editRefusedDark() = capture(darkTheme = true) { Edit(editing.copy(units = "1,5", refused = true)) }

    @Test
    fun editOfARefusedReport() = capture(darkTheme = false) { Edit(editing.copy(reportRefused = true)) }

    @Test
    fun editOfARefusedReportDark() = capture(darkTheme = true) { Edit(editing.copy(reportRefused = true)) }

    @Test
    fun addProduct() = capture(darkTheme = false) { AddProductScreen(leftOut, onSearchChange = {}, onPick = {}) }

    @Test
    fun addProductDark() = capture(darkTheme = true) { AddProductScreen(leftOut, onSearchChange = {}, onPick = {}) }

    @Composable
    private fun Detail(status: SendStatus) =
        CountDetailScreen(CountDetailUiState(CountDetail(LONG_AUTHOR, AT, status, products)), onEdit = {}, onAddProduct = {})

    @Composable
    private fun EditedReport() = CountDetailScreen(
        state = CountDetailUiState(
            CountDetail(LONG_AUTHOR, "18:45", SendStatus.Sent, products, start = "28/12/2026 18:02", edits, canEdit = true),
        ),
        onEdit = {},
        onAddProduct = {},
    )

    @Composable
    private fun Edit(state: CountEditUiState) = CountEditScreen(state, onUnitsChange = {}, onSave = {})

    private fun capture(darkTheme: Boolean, content: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme) { Surface { content() } } }
        compose.onRoot().captureRoboImage()
    }

    /** Invented data (security.md). */
    private companion object {
        const val AT = "28/12/2026 18:45"
        const val LONG_AUTHOR = "maria.aparecida.santos.albuquerque"

        val rejected = SendStatus.Rejected("UNKNOWN_PRODUCT")

        val history = CountHistoryUiState(
            listOf(
                HistoryItem(
                    UUID(0, 1), LONG_AUTHOR, "18:45", itemCount = 12, hasNotes = true, start = "28/12/2026 18:02", edited = true,
                ),
                HistoryItem(UUID(0, 2), "ana", "27/12/2026 09:10", itemCount = 1, hasNotes = false),
                HistoryItem(UUID(0, 3), author = null, "26/12/2026 22:05", itemCount = 4, hasNotes = false),
            ),
        )

        val edits = listOf(
            ReportEdit(UUID(0, 1), "Água com gás", "ana", "29/12/2026 08:20", 12, 0, SendStatus.Pending),
            ReportEdit(
                UUID(0, 2),
                "Refrigerante de guaraná zero açúcar, lata de 350 ml",
                LONG_AUTHOR,
                "28/12/2026 19:05",
                1248,
                1284,
                SendStatus.Rejected("EDITED_AT_IN_FUTURE"),
            ),
            ReportEdit(UUID(0, 3), product = null, author = null, "28/12/2026 19:00", null, 7, SendStatus.Sent),
        )

        val editing = CountEditUiState(
            loaded = true,
            product = "Refrigerante de guaraná zero açúcar, lata de 350 ml",
            current = 1284,
            units = "1248",
        )

        val leftOut = AddProductUiState(
            listOf(
                LeftOutProduct(UUID(0, 1), "Água com gás", "Distribuidora Aurora"),
                LeftOutProduct(UUID(0, 2), "Refrigerante de guaraná zero açúcar, lata de 350 ml", "Boreal"),
                LeftOutProduct(UUID(0, 3), "Suco de uva", supplier = null),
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
