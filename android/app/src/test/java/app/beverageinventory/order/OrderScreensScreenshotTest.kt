package app.beverageinventory.order

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.domain.PackageType
import app.beverageinventory.history.CountHistoryUiState
import app.beverageinventory.history.HistoryItem
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The counts to order from, and both steps of an order, in light and dark, with long pt-BR texts (Roborazzi, #67, #121). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class OrderScreensScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun orders() = capture(darkTheme = false) { OrdersScreen(counts, onOpen = {}) }

    @Test
    fun ordersDark() = capture(darkTheme = true) { OrdersScreen(counts, onOpen = {}) }

    @Test
    fun noCountToOrderFrom() = capture(darkTheme = false) { OrdersScreen(CountHistoryUiState(emptyList()), onOpen = {}) }

    @Test
    fun order() = capture(darkTheme = false) { OrderScreen(order, OrderActions()) }

    @Test
    fun orderDark() = capture(darkTheme = true) { OrderScreen(order, OrderActions()) }

    @Test
    fun review() = capture(darkTheme = false) { OrderScreen(review, OrderActions()) }

    @Test
    fun reviewDark() = capture(darkTheme = true) { OrderScreen(review, OrderActions()) }

    @Test
    fun outdatedMessage() = capture(darkTheme = false) { OrderScreen(outdated, OrderActions()) }

    @Test
    fun outdatedMessageDark() = capture(darkTheme = true) { OrderScreen(outdated, OrderActions()) }

    @Test
    fun changedAfterItWasOpened() = capture(darkTheme = false) { OrderScreen(changed, OrderActions()) }

    @Test
    fun changedAfterItWasOpenedDark() = capture(darkTheme = true) { OrderScreen(changed, OrderActions()) }

    @Test
    fun discardWarning() = captureDialog(darkTheme = false) { DiscardOrderDialog(onConfirm = {}, onDismiss = {}) }

    @Test
    fun discardWarningDark() = captureDialog(darkTheme = true) { DiscardOrderDialog(onConfirm = {}, onDismiss = {}) }

    /** The narrowest phone in use, with the largest text most people choose. Tall, so the whole step is in the image. */
    @Test
    @Config(qualifiers = "w320dp-h1300dp-320dpi", fontScale = 1.3f)
    fun orderNarrowWithLargeText() = capture(darkTheme = false) { OrderScreen(order, OrderActions()) }

    @Test
    @Config(qualifiers = "w320dp-h1300dp-320dpi", fontScale = 1.3f)
    fun reviewNarrowWithLargeText() = capture(darkTheme = false) { OrderScreen(review, OrderActions()) }

    private fun capture(darkTheme: Boolean, content: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme) { Surface { content() } } }
        compose.onRoot().captureRoboImage()
    }

    private fun captureDialog(darkTheme: Boolean, dialog: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme, content = dialog) }
        compose.onNode(isDialog()).captureRoboImage()
    }

    /** Invented data (security.md). */
    private companion object {
        const val LONG_SUPPLIER = "Distribuidora de Bebidas e Refrigerantes Irmãos Conceição da Chapada"

        val counts = CountHistoryUiState(
            listOf(
                HistoryItem(UUID(0, 1), "maria.conceicao", "29/12/2026 18:40", itemCount = 42, hasNotes = true),
                HistoryItem(UUID(0, 2), author = null, "27/12/2026 09:05", itemCount = 1, hasNotes = false),
            ),
        )

        val order = OrderUiState(
            loaded = true,
            lines = listOf(
                OrderLine(UUID(0, 1), "Água com gás", null, SoldAs(PackageType.BOX, 12), 30, obstacle = OrderObstacle.SupplierDeleted),
                OrderLine(
                    UUID(0, 2),
                    "Refrigerante de guaraná zero açúcar, lata de 350 ml",
                    LONG_SUPPLIER,
                    SoldAs(PackageType.BUNDLE, 12),
                    countedUnits = 18,
                    packages = "19",
                ),
                OrderLine(UUID(0, 3), "Suco de uva", LONG_SUPPLIER, SoldAs(PackageType.CRATE, 6), 7, packages = "1,5", refused = true),
                OrderLine(UUID(0, 4), "Vinho tinto", "Empório São João", SoldAs(PackageType.UNIT, 1), countedUnits = 0),
            ),
        )

        val review = OrderUiState(
            loaded = true,
            reviewing = true,
            messages = listOf(
                SupplierMessage(
                    UUID(0, 1),
                    LONG_SUPPLIER,
                    "(11) 90000-0000",
                    "Olá! Segue o pedido de bebidas do restaurante (29/12/2026):\n" +
                        "• Refrigerante de guaraná zero açúcar, lata de 350 ml: 19 fardos (228 un)\n" +
                        "• Suco de uva: 1 engradado (6 un)\n" +
                        "Obrigado!",
                    opened = true,
                ),
                SupplierMessage(
                    UUID(0, 2),
                    "Empório São João",
                    whatsapp = null,
                    "Olá! Segue o pedido de bebidas do restaurante (29/12/2026):\n• Vinho tinto: 5 un\nObrigado!",
                ),
            ),
        )

        /** The order changed after one supplier was opened, and another one was left without anything. */
        val changed = review.copy(
            messages = listOf(review.messages.first().copy(changed = true), review.messages.last()),
            withdrawn = listOf("Adega Serra Azul"),
        )

        /** Edited, then the order changed, on a phone that could not open WhatsApp. */
        val outdated = review.copy(
            messages = listOf(
                review.messages.last().copy(
                    text = "Bom dia! Podem mandar 5 vinhos até sexta?",
                    outdated = true,
                    cannotOpen = true,
                ),
            ),
        )
    }
}
