package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class NameSearchTest {

    @ParameterizedTest
    @ValueSource(strings = ["agua", "Água", "ÁGUA", "água com", "gas", "GÁS", "a", "A\u0301gua"])
    fun `a name is found whatever the case and the accents`(typed: String) {
        assertThat(NameSearch.matches("Água com gás", typed)).isTrue()
    }

    /** Some keyboards and imports write the accent as a character of its own. */
    @Test
    fun `a name with its accents apart is found too`() {
        assertThat(NameSearch.matches("Guarana\u0301", "guaraná")).isTrue()
    }

    @ParameterizedTest
    @ValueSource(strings = ["suco", "aguas", "agua gas", "águá com gasx"])
    fun `a name without what was typed is not found`(typed: String) {
        assertThat(NameSearch.matches("Água com gás", typed)).isFalse()
    }

    /** The keyboard of a phone adds a space after a suggested word. */
    @Test
    fun `the spaces around what was typed do not count`() {
        assertThat(NameSearch.matches("Água", " agua ")).isTrue()
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "  "])
    fun `a blank search finds every name`(typed: String) {
        assertThat(NameSearch.matches("Água", typed)).isTrue()
    }
}
