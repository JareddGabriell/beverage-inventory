package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class CountRulesTest {

    @Test
    fun `the units are read as typed`() {
        assertThat(CountRules.unitsOf("7")).isEqualTo(TypedUnits.Counted(7))
        assertThat(CountRules.unitsOf(" 12 ")).isEqualTo(TypedUnits.Counted(12))
    }

    /** An empty shelf is counted as zero, and a product that was not counted is not. */
    @Test
    fun `zero is a count and an empty field is not`() {
        assertThat(CountRules.unitsOf("0")).isEqualTo(TypedUnits.Counted(0))
        assertThat(CountRules.unitsOf("")).isEqualTo(TypedUnits.Empty)
        assertThat(CountRules.unitsOf("  ")).isEqualTo(TypedUnits.Empty)
    }

    /** The last one is one more than an Int holds. */
    @ParameterizedTest
    @ValueSource(strings = ["-1", "+6", "1,5", "1.5", "1 2", "seis", "\u0666", "2147483648"])
    fun `anything but a whole number from 0 is refused`(typed: String) {
        assertThat(CountRules.unitsOf(typed)).isEqualTo(TypedUnits.Refused)
    }

    @Test
    fun `one more package adds its units to what is typed`() {
        assertThat(CountRules.plusPackage("5", unitsPerPackage = 6)).isEqualTo(11)
        assertThat(CountRules.plusPackage("", unitsPerPackage = 6)).isEqualTo(6)
        assertThat(CountRules.plusPackage("0", unitsPerPackage = 1)).isEqualTo(1)
    }

    @Test
    fun `a package is not added to what cannot be read`() {
        assertThat(CountRules.plusPackage("1,5", unitsPerPackage = 6)).isNull()
    }

    @Test
    fun `a sum that does not fit in an Int is not made`() {
        assertThat(CountRules.plusPackage("${Int.MAX_VALUE - 6}", unitsPerPackage = 6)).isEqualTo(Int.MAX_VALUE)
        assertThat(CountRules.plusPackage("${Int.MAX_VALUE - 5}", unitsPerPackage = 6)).isNull()
    }

    @Test
    fun `a product is low at its minimum and below`() {
        val levels = StockLevels(minimum = 10, target = 24)

        assertThat(levels.isLow(units = 9)).isTrue()
        assertThat(levels.isLow(units = 10)).isTrue()
        assertThat(levels.isLow(units = 11)).isFalse()
    }
}
