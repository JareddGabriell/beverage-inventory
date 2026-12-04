package app.beverageinventory.domain

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import org.junit.jupiter.api.Test

class PackageMathTest {

    @Test
    fun `an exact multiple fills whole packages`() {
        assertThat(PackageMath.wholePackages(units = 24, unitsPerPackage = 12)).isEqualTo(2)
    }

    @Test
    fun `a remainder opens one more package`() {
        assertThat(PackageMath.wholePackages(units = 25, unitsPerPackage = 12)).isEqualTo(3)
    }

    @Test
    fun `fewer units than a package still need one package`() {
        assertThat(PackageMath.wholePackages(units = 1, unitsPerPackage = 12)).isEqualTo(1)
    }

    @Test
    fun `zero units need no package`() {
        assertThat(PackageMath.wholePackages(units = 0, unitsPerPackage = 12)).isEqualTo(0)
    }

    @Test
    fun `negative units are rejected`() {
        assertFailure { PackageMath.wholePackages(units = -1, unitsPerPackage = 12) }
            .isInstanceOf<IllegalArgumentException>()
    }

    @Test
    fun `a package must hold at least one unit`() {
        assertFailure { PackageMath.wholePackages(units = 5, unitsPerPackage = 0) }
            .isInstanceOf<IllegalArgumentException>()
    }
}
