package app.beverageinventory.product

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.domain.ProductProblem
import app.beverageinventory.domain.StockLevels
import app.beverageinventory.supplier.SupplierItem
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The products of a supplier and their editor in light and dark, with long pt-BR names (Roborazzi). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ProductScreensScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun productsOfTheManager() = capture(darkTheme = false) { Products(isManager = true) }

    @Test
    fun productsOfTheManagerDark() = capture(darkTheme = true) { Products(isManager = true) }

    @Test
    fun productsOfStaff() = capture(darkTheme = false) { Products(isManager = false) }

    @Test
    fun productsOfStaffDark() = capture(darkTheme = true) { Products(isManager = false) }

    /** The narrowest phone in use, with the largest text most people choose. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi", fontScale = 1.3f)
    fun productsNarrowWithLargeText() = capture(darkTheme = false) { Products(isManager = true) }

    @Test
    fun noProducts() = capture(darkTheme = false) { Products(isManager = true, products = emptyList()) }

    @Test
    fun editor() = capture(darkTheme = false) { Editor(existing) }

    @Test
    fun editorDark() = capture(darkTheme = true) { Editor(existing) }

    @Test
    fun editorRefused() = capture(darkTheme = false) { Editor(refused) }

    @Test
    fun editorRefusedDark() = capture(darkTheme = true) { Editor(refused) }

    @Test
    fun editorOfADeletedProduct() = capture(darkTheme = false) { Editor(deleted) }

    @Test
    fun editorOfADeletedProductDark() = capture(darkTheme = true) { Editor(deleted) }

    @Test
    fun deleteWarning() = captureDialog(darkTheme = false)

    @Test
    fun deleteWarningDark() = captureDialog(darkTheme = true)

    @Composable
    private fun Products(isManager: Boolean, products: List<ProductItem> = longNames) {
        SupplierProductsScreen(SupplierProductsUiState(supplier, products), isManager, SupplierProductsActions())
    }

    @Composable
    private fun Editor(state: ProductEditorUiState) {
        ProductEditorScreen(state, ProductEditorActions())
    }

    private fun capture(darkTheme: Boolean, content: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme) { Surface(content = content) } }
        compose.onRoot().captureRoboImage()
    }

    private fun captureDialog(darkTheme: Boolean) {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = darkTheme) { ProductDeleteDialog(onConfirm = {}, onDismiss = {}) }
        }
        compose.onNode(isDialog()).captureRoboImage()
    }

    /** Invented data (security.md). */
    private companion object {
        const val LONG_NAME = "Refrigerante de guaraná sem açúcar da Chapada, edição de verão"
        const val DESCRIPTION = "Garrafa retornável de 1 litro. Conferir a validade na entrega."

        val supplier = SupplierItem(
            UUID.nameUUIDFromBytes("supplier".toByteArray()),
            "Distribuidora de Bebidas e Refrigerantes Irmãos Conceição",
            "(11) 90000-0000",
            "Entrega às terças e quintas, só pela manhã.",
        )

        fun item(name: String, unitsPerPackage: Int, description: String? = null, stockLevels: StockLevels? = null) =
            ProductItem(UUID.nameUUIDFromBytes(name.toByteArray()), name, description, unitsPerPackage, stockLevels)

        val longNames = listOf(
            item("Água com gás", unitsPerPackage = 1),
            item(LONG_NAME, unitsPerPackage = 12, DESCRIPTION, StockLevels(24, 120)),
            item("Suco de uva", unitsPerPackage = 6, stockLevels = StockLevels(10, 24)),
        )
        val existing = ProductEditorUiState(
            exists = true,
            name = LONG_NAME,
            description = DESCRIPTION,
            unitsPerPackage = "12",
            minimum = "24",
            target = "120",
        )
        val deleted = existing.copy(exists = false, productDeleted = true)
        val refused = ProductEditorUiState(
            name = "Suco de uva",
            unitsPerPackage = "0",
            minimum = "30",
            target = "24",
            problems = setOf(ProductProblem.UnitsPerPackageInvalid, ProductProblem.MinimumAboveTarget),
        )
    }
}
