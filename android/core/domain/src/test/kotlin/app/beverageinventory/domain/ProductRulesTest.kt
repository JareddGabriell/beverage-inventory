package app.beverageinventory.domain

import app.beverageinventory.domain.ProductProblem.MinimumAboveTarget
import app.beverageinventory.domain.ProductProblem.MinimumInvalid
import app.beverageinventory.domain.ProductProblem.MinimumMissing
import app.beverageinventory.domain.ProductProblem.TargetInvalid
import app.beverageinventory.domain.ProductProblem.TargetMissing
import app.beverageinventory.domain.ProductProblem.UnitsPerPackageInvalid
import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** The rules of the server (PushRules), checked on the text of the fields. */
class ProductRulesTest {

    @Test
    fun `a product has its units per package and both stock levels`() {
        assertThat(ProductRules.numbersOf("6", "10", "24")).isEqualTo(valid(6, StockLevels(10, 24)))
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "  "])
    fun `the stock levels may be left out together`(blank: String) {
        assertThat(ProductRules.numbersOf("6", blank, blank)).isEqualTo(valid(6, null))
    }

    @Test
    fun `the smallest numbers are accepted`() {
        assertThat(ProductRules.numbersOf("1", "0", "0")).isEqualTo(valid(1, StockLevels(0, 0)))
    }

    @Test
    fun `spaces around a number are ignored`() {
        assertThat(ProductRules.numbersOf(" 6 ", " 10", "24 ")).isEqualTo(valid(6, StockLevels(10, 24)))
    }

    /** "1,5" must not become 15, nor 1. The last one is one more than an Int holds. */
    @ParameterizedTest
    @ValueSource(strings = ["", " ", "0", "-1", "+6", "1,5", "1.5", "1 2", "seis", "\u0666", "2147483648"])
    fun `units per package are a whole number from 1`(typed: String) {
        assertThat(ProductRules.numbersOf(typed, "", "")).isEqualTo(refused(UnitsPerPackageInvalid))
    }

    @ParameterizedTest
    @ValueSource(strings = ["-1", "1,5", "dez", "2147483648"])
    fun `a stock level is a whole number from 0`(typed: String) {
        assertThat(ProductRules.numbersOf("6", typed, "24")).isEqualTo(refused(MinimumInvalid))
        assertThat(ProductRules.numbersOf("6", "10", typed)).isEqualTo(refused(TargetInvalid))
    }

    @Test
    fun `one stock level needs the other`() {
        assertThat(ProductRules.numbersOf("6", "", "24")).isEqualTo(refused(MinimumMissing))
        assertThat(ProductRules.numbersOf("6", "10", "")).isEqualTo(refused(TargetMissing))
    }

    @Test
    fun `the minimum is not above the target`() {
        assertThat(ProductRules.numbersOf("6", "24", "24")).isEqualTo(valid(6, StockLevels(24, 24)))
        assertThat(ProductRules.numbersOf("6", "25", "24")).isEqualTo(refused(MinimumAboveTarget))
    }

    /** So the manager corrects them in one go. */
    @Test
    fun `every problem is told at once`() {
        assertThat(ProductRules.numbersOf("0", "x", "")).isEqualTo(refused(UnitsPerPackageInvalid, MinimumInvalid, TargetMissing))
        assertThat(ProductRules.numbersOf("0", "25", "24")).isEqualTo(refused(UnitsPerPackageInvalid, MinimumAboveTarget))
        assertThat(ProductRules.numbersOf("6", "x", "y")).isEqualTo(refused(MinimumInvalid, TargetInvalid))
    }

    private fun valid(unitsPerPackage: Int, stockLevels: StockLevels?) =
        ProductNumbers.Valid(unitsPerPackage, stockLevels)

    private fun refused(vararg problems: ProductProblem) = ProductNumbers.Refused(problems.toSet())
}
