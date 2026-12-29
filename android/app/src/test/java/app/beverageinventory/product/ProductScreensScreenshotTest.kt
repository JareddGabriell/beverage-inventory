package app.beverageinventory.product

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.domain.PackageType
import app.beverageinventory.domain.ProductProblem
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
    fun editorOfASingleUnit() = capture(darkTheme = false) { Editor(singleUnit) }

    @Test
    fun editorOfASingleUnitDark() = capture(darkTheme = true) { Editor(singleUnit) }

    @Test
    fun packageTypes() = captureTypes(darkTheme = false)

    @Test
    fun packageTypesDark() = captureTypes(darkTheme = true)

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

    /** The items outside the list, whose window Robolectric does not draw (docs/testing/README.md). */
    private fun captureTypes(darkTheme: Boolean) {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = darkTheme) {
                Surface(color = MenuDefaults.containerColor) {
                    Column(Modifier.width(IntrinsicSize.Max)) { PackageTypeItems(onSelect = {}) }
                }
            }
        }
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

        fun item(name: String, packageType: PackageType, unitsPerPackage: Int, description: String? = null) =
            ProductItem(UUID.nameUUIDFromBytes(name.toByteArray()), name, description, packageType, unitsPerPackage)

        val longNames = listOf(
            item("Água com gás", PackageType.UNIT, unitsPerPackage = 1),
            item(LONG_NAME, PackageType.CRATE, unitsPerPackage = 12, DESCRIPTION),
            item("Suco de uva", PackageType.BOX, unitsPerPackage = 6),
        )
        val existing = ProductEditorUiState(
            exists = true,
            name = LONG_NAME,
            description = DESCRIPTION,
            packageType = PackageType.CRATE,
            unitsPerPackage = "12",
        )
        val singleUnit = existing.copy(packageType = PackageType.UNIT, unitsPerPackage = "1")
        val deleted = existing.copy(exists = false, productDeleted = true)
        val refused = ProductEditorUiState(
            name = "Suco de uva",
            unitsPerPackage = "0",
            problems = setOf(ProductProblem.PackageTypeMissing, ProductProblem.UnitsPerPackageInvalid),
        )
    }
}
