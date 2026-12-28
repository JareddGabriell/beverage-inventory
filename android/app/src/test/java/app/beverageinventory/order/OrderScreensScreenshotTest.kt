package app.beverageinventory.order

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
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

/** The orders and the review of one in light and dark, with long pt-BR texts (Roborazzi, #67). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class OrderScreensScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun orders() = capture(darkTheme = false) { OrdersScreen(orders, onOpen = {}) }

    @Test
    fun ordersDark() = capture(darkTheme = true) { OrdersScreen(orders, onOpen = {}) }

    @Test
    fun nothingToOrder() = capture(darkTheme = false) { OrdersScreen(OrdersUiState(emptyList()), onOpen = {}) }

    @Test
    fun order() = capture(darkTheme = false) { SupplierOrderScreen(order, SupplierOrderActions()) }

    @Test
    fun orderDark() = capture(darkTheme = true) { SupplierOrderScreen(order, SupplierOrderActions()) }

    @Test
    fun outdatedMessage() = capture(darkTheme = false) { SupplierOrderScreen(outdated, SupplierOrderActions()) }

    @Test
    fun outdatedMessageDark() = capture(darkTheme = true) { SupplierOrderScreen(outdated, SupplierOrderActions()) }

    /** The narrowest phone in use, with the largest text most people choose. Tall, so the whole order is in the image. */
    @Test
    @Config(qualifiers = "w320dp-h1400dp-320dpi", fontScale = 1.3f)
    fun orderNarrowWithLargeText() = capture(darkTheme = false) { SupplierOrderScreen(order, SupplierOrderActions()) }

    private fun capture(darkTheme: Boolean, content: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme) { Surface { content() } } }
        compose.onRoot().captureRoboImage()
    }

    /** Invented data (security.md). */
    private companion object {
        const val LONG_SUPPLIER = "Distribuidora de Bebidas e Refrigerantes Irmãos Conceição da Chapada"

        val orders = OrdersUiState(
            listOf(
                OrderSummary(UUID(0, 1), LONG_SUPPLIER, products = 12),
                OrderSummary(UUID(0, 2), "Empório São João", products = 1),
            ),
        )

        val order = SupplierOrderUiState(
            supplierName = LONG_SUPPLIER,
            whatsapp = "(11) 90000-0000",
            lines = listOf(
                OrderLine(UUID(0, 1), "Água com gás", countedUnits = 0, target = 48, unitsPerPackage = 12, packages = 0),
                OrderLine(
                    UUID(0, 2),
                    "Refrigerante de guaraná zero açúcar, lata de 350 ml",
                    countedUnits = 18,
                    target = 240,
                    unitsPerPackage = 12,
                    packages = 19,
                ),
                OrderLine(UUID(0, 3), "Suco de uva", countedUnits = 7, target = 12, unitsPerPackage = 6, packages = 1),
            ),
            message = "Olá! Segue o pedido de bebidas do restaurante (28/12/2026):\n" +
                "• Refrigerante de guaraná zero açúcar, lata de 350 ml: 228 un\n" +
                "• Suco de uva: 6 un\n" +
                "Obrigado!",
        )

        /** Edited, then adjusted, for a supplier without a number, on a phone that could not open WhatsApp. */
        val outdated = order.copy(
            whatsapp = null,
            lines = order.lines.takeLast(1),
            message = "Bom dia! Podem mandar 12 sucos de uva até sexta?",
            outdated = true,
            cannotOpen = true,
        )
    }
}
