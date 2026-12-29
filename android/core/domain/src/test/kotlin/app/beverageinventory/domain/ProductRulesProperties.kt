package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotEmpty
import assertk.assertions.isTrue
import net.jqwik.api.Arbitraries
import net.jqwik.api.Arbitrary
import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.Provide
import net.jqwik.api.Tuple
import net.jqwik.api.constraints.WithNull

/** Properties of [ProductRules], checked by jqwik on random inputs. */
class ProductRulesProperties {

    /** A refusal without a reason would leave the manager in front of a button that does nothing. */
    @Property
    fun `whatever is picked and typed, the package is read as typed or a problem is told`(
        @ForAll @WithNull type: PackageType?,
        @ForAll("typedTexts") units: String,
    ) {
        when (val read = ProductRules.packageOf(type, units)) {
            is ProductPackage.Refused -> assertThat(read.problems).isNotEmpty()
            is ProductPackage.Valid -> {
                assertThat(read).isEqualTo(ProductPackage.Valid(type!!, units.trim().toInt()))
                assertThat(type.holds(read.units)).isTrue()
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
