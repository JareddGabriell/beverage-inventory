package app.beverageinventory.count

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.supplier.SupplierItem
import app.beverageinventory.supplier.SuppliersUiState
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The supplier to count and its count in light and dark, with long pt-BR names (Roborazzi). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class CountScreensScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun suppliers() = capture(darkTheme = false) { CountSuppliersScreen(suppliers, onOpen = {}) }

    @Test
    fun suppliersDark() = capture(darkTheme = true) { CountSuppliersScreen(suppliers, onOpen = {}) }

    @Test
    fun count() = capture(darkTheme = false) { Count(typed) }

    @Test
    fun countDark() = capture(darkTheme = true) { Count(typed) }

    @Test
    fun countRefused() = captureTheEnd(darkTheme = false)

    @Test
    fun countRefusedDark() = captureTheEnd(darkTheme = true)

    /** The narrowest phone in use, with the largest text most people choose. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi", fontScale = 1.3f)
    fun countNarrowWithLargeText() = capture(darkTheme = false) { Count(typed) }

    @Test
    fun incompleteWarning() = captureDialog(darkTheme = false) { Incomplete() }

    @Test
    fun incompleteWarningDark() = captureDialog(darkTheme = true) { Incomplete() }

    @Test
    fun discardWarning() = captureDialog(darkTheme = false) { DiscardCountDialog(onConfirm = {}, onDismiss = {}) }

    @Test
    fun discardWarningDark() = captureDialog(darkTheme = true) { DiscardCountDialog(onConfirm = {}, onDismiss = {}) }

    @Composable
    private fun Incomplete() = IncompleteCountDialog(leftOut = 2, onConfirm = {}, onDismiss = {})

    @Composable
    private fun Count(items: List<CountItem>) {
        SupplierCountScreen(SupplierCountUiState(supplierName = LONG_SUPPLIER, items = items), SupplierCountActions())
    }

    private fun capture(darkTheme: Boolean, content: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme) { Surface(content = content) } }
        compose.onRoot().captureRoboImage()
    }

    /** The end of the list, with the button and what it says about a refused number. */
    private fun captureTheEnd(darkTheme: Boolean) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme) { Surface { Count(refused) } } }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Salvar contagem"))
        compose.onRoot().captureRoboImage()
    }

    private fun captureDialog(darkTheme: Boolean, dialog: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme, content = dialog) }
        compose.onNode(isDialog()).captureRoboImage()
    }

    /** Invented data (security.md). */
    private companion object {
        const val LONG_SUPPLIER = "Distribuidora de Bebidas e Refrigerantes Irmãos Conceição"
        const val LONG_NAME = "Refrigerante de guaraná sem açúcar da Chapada, edição de verão"

        val suppliers = SuppliersUiState(
            listOf("Aurora", LONG_SUPPLIER, "Sucos do Cerrado").map { SupplierItem(idOf(it), it, null, null) },
        )

        val typed = listOf(
            CountItem(idOf("water"), "Água com gás", null, unitsPerPackage = 1),
            CountItem(
                idOf("soda"),
                LONG_NAME,
                "Garrafa retornável de 1 litro. Conferir a validade na entrega.",
                unitsPerPackage = 12,
                lastCount = PreviousCount(18, "14/03/2026 12:00"),
                reachedMinimum = 24,
                units = "36",
                note = "2 garrafas trincadas",
            ),
            CountItem(
                idOf("juice"),
                "Suco de uva",
                null,
                unitsPerPackage = 6,
                lastCount = PreviousCount(30, "14/03/2026 12:00"),
                units = "30",
            ),
        )
        val refused = typed.map { if (it.name == "Suco de uva") it.copy(units = "1,5", refused = true) else it }

        fun idOf(name: String): UUID = UUID.nameUUIDFromBytes(name.toByteArray())
    }
}
