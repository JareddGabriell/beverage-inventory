package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThanOrEqualTo
import assertk.assertions.isNotEmpty
import net.jqwik.api.Arbitraries
import net.jqwik.api.Arbitrary
import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.Provide
import net.jqwik.api.Tuple
import net.jqwik.api.constraints.IntRange
import net.jqwik.api.constraints.Positive

/** Properties of [ProductRules], checked by jqwik on random inputs. */
class ProductRulesProperties {

    @Property
    fun `two stock levels are accepted exactly when the minimum is not above the target`(
        @ForAll @Positive unitsPerPackage: Int,
        @ForAll @IntRange(min = 0, max = Int.MAX_VALUE) minimum: Int,
        @ForAll @IntRange(min = 0, max = Int.MAX_VALUE) target: Int,
    ) {
        val expected = if (minimum <= target) {
            ProductNumbers.Valid(unitsPerPackage, StockLevels(minimum, target))
        } else {
            ProductNumbers.Refused(setOf(ProductProblem.MinimumAboveTarget))
        }

        assertThat(ProductRules.numbersOf("$unitsPerPackage", "$minimum", "$target")).isEqualTo(expected)
    }

    /** A refusal without a reason would leave the manager in front of a button that does nothing. */
    @Property
    fun `whatever is typed, the numbers are read as typed or a problem is told`(
        @ForAll("typedTexts") unitsPerPackage: String,
        @ForAll("typedTexts") minimum: String,
        @ForAll("typedTexts") target: String,
    ) {
        when (val numbers = ProductRules.numbersOf(unitsPerPackage, minimum, target)) {
            is ProductNumbers.Refused -> assertThat(numbers.problems).isNotEmpty()
            is ProductNumbers.Valid -> {
                assertThat(numbers.unitsPerPackage).isGreaterThanOrEqualTo(1)
                assertThat(numbers.unitsPerPackage).isEqualTo(unitsPerPackage.trim().toInt())
                assertThat(numbers.stockLevels?.minimum).isEqualTo(minimum.trim().ifEmpty { null }?.toInt())
                assertThat(numbers.stockLevels?.target).isEqualTo(target.trim().ifEmpty { null }?.toInt())
            }
        }
    }

    @Provide
    fun typedTexts(): Arbitrary<String> = Arbitraries.frequencyOf(
        Tuple.of(3, Arbitraries.strings().numeric().ofMinLength(1).ofMaxLength(3)),
        Tuple.of(1, Arbitraries.strings().withChars("0123456789-+,. x").ofMaxLength(11)),
        Tuple.of(1, Arbitraries.just("")),
    )
}
