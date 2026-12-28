package app.beverageinventory.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.settings.ThemeMode
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The theme setting: three options in pt-BR, one of them selected (#69). */
@RunWith(AndroidJUnit4::class)
class ThemeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val selected = mutableListOf<ThemeMode>()

    @Test
    fun theOptionsAreSystemLightAndDark() {
        show(ThemeMode.System)

        assertThat(texts(isOption)).containsExactly("Sistema", "Claro", "Escuro")
    }

    @Test
    fun onlyTheModeInUseIsSelected() {
        show(ThemeMode.Dark)

        assertThat(texts(isOption and isSelected())).containsExactly("Escuro")
    }

    @Test
    fun aTapOnAnOptionSelectsItsMode() {
        show(ThemeMode.System)

        for (option in listOf("Claro", "Escuro", "Sistema")) compose.onNode(isOption and hasText(option)).performClick()

        assertThat(selected).containsExactly(ThemeMode.Light, ThemeMode.Dark, ThemeMode.System)
    }

    /** Showing "Sistema" for a moment would say what may not be true. */
    @Test
    fun whileTheSettingIsReadNothingIsSelected() {
        show(mode = null)

        assertThat(texts(isOption)).containsExactly("Sistema", "Claro", "Escuro")
        assertThat(texts(isOption and isSelected())).isEmpty()
    }

    private fun texts(matcher: SemanticsMatcher): List<String> = compose.onAllNodes(matcher).fetchSemanticsNodes()
        .map { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString() }

    private fun show(mode: ThemeMode?) = compose.setContent {
        BeverageInventoryTheme { ThemeScreen(ThemeUiState(mode), onSelect = { selected += it }) }
    }

    private companion object {
        /** What a screen reader announces as one of a set, with its state. */
        val isOption = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
    }
}
