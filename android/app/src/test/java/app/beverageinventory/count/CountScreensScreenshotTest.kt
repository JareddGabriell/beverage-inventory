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
import app.beverageinventory.domain.PackageType
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The count of the whole stock in light and dark, with long pt-BR names (Roborazzi). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class CountScreensScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun count() = capture(darkTheme = false) { Count(typed) }

    @Test
    fun countDark() = capture(darkTheme = true) { Count(typed) }

    @Test
    fun countSearch() = capture(darkTheme = false) { Search("suco") }

    @Test
    fun countSearchDark() = capture(darkTheme = true) { Search("suco") }

    @Test
    fun countSearchEmpty() = capture(darkTheme = false) { Search("vinho") }

    @Test
    fun countFinalized() = capture(darkTheme = false) { Untyped(finalized = true) }

    @Test
    fun countFinalizedDark() = capture(darkTheme = true) { Untyped(finalized = true) }

    @Test
    fun noDraft() = capture(darkTheme = false) { Untyped(finalized = false) }

    @Test
    fun noDraftDark() = capture(darkTheme = true) { Untyped(finalized = false) }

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
        CountScreen(CountUiState(loaded = true, items = items, startedAt = STARTED_AT), CountActions())
    }

    @Composable
    private fun Search(search: String) =
        CountScreen(CountUiState(loaded = true, items = typed, search = search, startedAt = STARTED_AT), CountActions())

    @Composable
    private fun Untyped(finalized: Boolean) {
        val items = typed.map { it.copy(units = "", note = null) }
        CountScreen(CountUiState(loaded = true, items = items, finalized = finalized), CountActions())
    }

    private fun capture(darkTheme: Boolean, content: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme) { Surface(content = content) } }
        compose.onRoot().captureRoboImage()
    }

    /** The end of the list, with the button and what it says about a refused number. */
    private fun captureTheEnd(darkTheme: Boolean) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme) { Surface { Count(refused) } } }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Finalizar contagem"))
        compose.onRoot().captureRoboImage()
    }

    private fun captureDialog(darkTheme: Boolean, dialog: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme, content = dialog) }
        compose.onNode(isDialog()).captureRoboImage()
    }

    /** Invented data (security.md). */
    private companion object {
        const val STARTED_AT = "14/03/2026 14:30"
        const val LONG_NAME = "Refrigerante de guaraná sem açúcar da Chapada, edição de verão"

        val typed = listOf(
            CountItem(idOf("water"), "Água com gás", null, PackageType.UNIT, unitsPerPackage = 1, supplier = "Bebidas Boreal"),
            CountItem(
                idOf("soda"),
                LONG_NAME,
                "Garrafa retornável de 1 litro. Conferir a validade na entrega.",
                PackageType.CRATE,
                unitsPerPackage = 12,
                supplier = "Distribuidora Aurora de Bebidas e Alimentos da Chapada Ltda.",
                lastCount = PreviousCount(18, "14/03/2026 12:00"),
                units = "36",
                note = "2 garrafas trincadas",
            ),
            CountItem(
                idOf("juice"),
                "Suco de uva",
                null,
                PackageType.BOX,
                unitsPerPackage = 6,
                supplier = "Distribuidora Aurora",
                lastCount = PreviousCount(30, "14/03/2026 12:00"),
                units = "30",
            ),
        )
        val refused = typed.map { if (it.name == "Suco de uva") it.copy(units = "1,5", refused = true) else it }

        fun idOf(name: String): UUID = UUID.nameUUIDFromBytes(name.toByteArray())
    }
}
