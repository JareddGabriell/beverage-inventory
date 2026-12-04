package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isGreaterThanOrEqualTo
import assertk.assertions.isLessThan
import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.constraints.IntRange
import net.jqwik.api.constraints.Positive

/** Properties of [PackageMath], checked by jqwik on random inputs. */
class PackageMathProperties {

    @Property
    fun `whole packages hold every unit with less than one package to spare`(
        @ForAll @IntRange(min = 0, max = Int.MAX_VALUE) units: Int,
        @ForAll @Positive unitsPerPackage: Int,
    ) {
        val capacity = PackageMath.wholePackages(units, unitsPerPackage).toLong() * unitsPerPackage

        assertThat(capacity).isGreaterThanOrEqualTo(units.toLong())
        assertThat(capacity - units).isLessThan(unitsPerPackage.toLong())
    }
}
