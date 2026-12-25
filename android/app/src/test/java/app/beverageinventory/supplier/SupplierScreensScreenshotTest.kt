package app.beverageinventory.supplier

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The supplier list and editor in light and dark, with long pt-BR names (Roborazzi). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class SupplierScreensScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun suppliersOfTheManager() = capture(darkTheme = false) { Suppliers(isManager = true) }

    @Test
    fun suppliersOfTheManagerDark() = capture(darkTheme = true) { Suppliers(isManager = true) }

    @Test
    fun suppliersOfStaff() = capture(darkTheme = false) { Suppliers(isManager = false) }

    @Test
    fun suppliersOfStaffDark() = capture(darkTheme = true) { Suppliers(isManager = false) }

    /** The narrowest phone in use, with the largest text most people choose. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi", fontScale = 1.3f)
    fun suppliersNarrowWithLargeText() = capture(darkTheme = false) { Suppliers(isManager = true) }

    @Test
    fun noSuppliers() = capture(darkTheme = false) { Suppliers(isManager = true, suppliers = emptyList()) }

    @Test
    fun editor() = capture(darkTheme = false) { Editor(existing) }

    @Test
    fun editorDark() = capture(darkTheme = true) { Editor(existing) }

    @Test
    fun editorRefused() = capture(darkTheme = false) { Editor(refused) }

    @Test
    fun editorRefusedDark() = capture(darkTheme = true) { Editor(refused) }

    @Test
    fun deleteWarning() = captureDialog(darkTheme = false)

    @Test
    fun deleteWarningDark() = captureDialog(darkTheme = true)

    @Composable
    private fun Suppliers(isManager: Boolean, suppliers: List<SupplierItem> = longNames) {
        SuppliersScreen(SuppliersUiState(suppliers), isManager, onNew = {}, onEdit = {})
    }

    @Composable
    private fun Editor(state: SupplierEditorUiState) {
        SupplierEditorScreen(state, SupplierEditorActions())
    }

    private fun capture(darkTheme: Boolean, content: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme) { Surface(content = content) } }
        compose.onRoot().captureRoboImage()
    }

    private fun captureDialog(darkTheme: Boolean) {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = darkTheme) { SupplierDeleteDialog(onConfirm = {}, onDismiss = {}) }
        }
        compose.onNode(isDialog()).captureRoboImage()
    }

    /** Invented data (security.md). */
    private companion object {
        const val LONG_NAME = "Distribuidora de Bebidas e Refrigerantes Irmãos Conceição da Chapada"
        const val NOTES = "Entrega às terças e quintas, só pela manhã. Pedido mínimo de três fardos."

        fun item(name: String, whatsapp: String? = null, notes: String? = null) =
            SupplierItem(UUID.nameUUIDFromBytes(name.toByteArray()), name, whatsapp, notes)

        val longNames = listOf(
            item("Águas da Serra"),
            item(LONG_NAME, "(11) 90000-0000", NOTES),
            item("Empório São João", "(11) 2000-0000"),
        )
        val existing =
            SupplierEditorUiState(exists = true, name = LONG_NAME, whatsapp = "(11) 90000-0000", notes = NOTES)
        val refused = SupplierEditorUiState(name = "Empório São João", whatsapp = "2000-0000", whatsappRefused = true)
    }
}
