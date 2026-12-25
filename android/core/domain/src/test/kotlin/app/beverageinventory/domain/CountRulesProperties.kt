package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import net.jqwik.api.Arbitraries
import net.jqwik.api.Arbitrary
import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.Provide
import net.jqwik.api.Tuple
import net.jqwik.api.constraints.IntRange

/** Properties of [CountRules], checked by jqwik on random inputs. */
class CountRulesProperties {

    /** What is saved is never another number than the one on the screen. */
    @Property
    fun `whatever is typed, it is read as typed, empty or refused`(@ForAll("typedTexts") typed: String) {
        val expected = when {
            typed.isBlank() -> TypedUnits.Empty
            typed.trim().all { it in '0'..'9' } && typed.trim().toLong() <= Int.MAX_VALUE ->
                TypedUnits.Counted(typed.trim().toInt())
            else -> TypedUnits.Refused
        }

        assertThat(CountRules.unitsOf(typed)).isEqualTo(expected)
    }

    @Property
    fun `packages added one by one are the packages times their units`(
        @ForAll @IntRange(min = 0, max = 1_000) counted: Int,
        @ForAll @IntRange(min = 1, max = 48) unitsPerPackage: Int,
        @ForAll @IntRange(min = 1, max = 30) packages: Int,
    ) {
        var typed = "$counted"
        repeat(packages) { typed = "${CountRules.plusPackage(typed, unitsPerPackage)}" }

        assertThat(typed).isEqualTo("${counted + packages * unitsPerPackage}")
    }

    @Provide
    fun typedTexts(): Arbitrary<String> = Arbitraries.frequencyOf(
        Tuple.of(3, Arbitraries.strings().numeric().ofMinLength(1).ofMaxLength(11)),
        Tuple.of(2, Arbitraries.strings().withChars("0123456789-+,. x").ofMaxLength(11)),
        Tuple.of(1, Arbitraries.just("")),
    )
}
