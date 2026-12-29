package app.beverageinventory.domain

import app.beverageinventory.domain.ProductProblem.PackageTypeMissing
import app.beverageinventory.domain.ProductProblem.UnitsPerPackageInvalid
import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource

/** The rules of the server (PushRules), checked on the text of the fields. */
class ProductRulesTest {

    @ParameterizedTest
    @EnumSource(PackageType::class, names = ["UNIT"], mode = EnumSource.Mode.EXCLUDE)
    fun `a package has its type and its units`(type: PackageType) {
        assertThat(ProductRules.packageOf(type, "12")).isEqualTo(ProductPackage.Valid(type, 12))
        assertThat(ProductRules.packageOf(type, "1")).isEqualTo(ProductPackage.Valid(type, 1))
        assertThat(ProductRules.packageOf(type, " 6 ")).isEqualTo(ProductPackage.Valid(type, 6))
    }

    @Test
    fun `a single unit holds only one`() {
        assertThat(ProductRules.packageOf(PackageType.UNIT, "1")).isEqualTo(ProductPackage.Valid(PackageType.UNIT, 1))
        assertThat(ProductRules.packageOf(PackageType.UNIT, "6")).isEqualTo(refused(UnitsPerPackageInvalid))
    }

    @Test
    fun `a package needs a type`() {
        assertThat(ProductRules.packageOf(null, "6")).isEqualTo(refused(PackageTypeMissing))
    }

    /** "1,5" must not become 15, nor 1. The last one is one more than an Int holds. */
    @ParameterizedTest
    @ValueSource(strings = ["", " ", "0", "-1", "+6", "1,5", "1.5", "1 2", "seis", "\u0666", "2147483648"])
    fun `the units of a package are a whole number from 1`(typed: String) {
        assertThat(ProductRules.packageOf(PackageType.BOX, typed)).isEqualTo(refused(UnitsPerPackageInvalid))
    }

    /** So the manager corrects them in one go. */
    @Test
    fun `both problems of a package are told at once`() {
        assertThat(ProductRules.packageOf(null, "0")).isEqualTo(refused(PackageTypeMissing, UnitsPerPackageInvalid))
    }

    private fun refused(vararg problems: ProductProblem) = ProductPackage.Refused(problems.toSet())
}
