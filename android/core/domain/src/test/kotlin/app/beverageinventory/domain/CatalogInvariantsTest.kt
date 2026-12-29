package app.beverageinventory.domain

import assertk.assertFailure
import assertk.assertions.isInstanceOf
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * The package rules of the server's schema, repeated in the domain types:
 * product_units_per_package_check (V1) and product_unit_holds_one_check (V7).
 */
class CatalogInvariantsTest {

    @Test
    fun `a product holds at least one unit per package`() {
        assertFailure {
            Product(
                id = UUID.randomUUID(),
                supplierId = UUID.randomUUID(),
                name = "Agua sem gas 500 ml",
                packageType = PackageType.BOX,
                unitsPerPackage = 0,
            )
        }.isInstanceOf<IllegalArgumentException>()
    }

    @Test
    fun `a product sold by the unit holds exactly one`() {
        assertFailure {
            Product(
                id = UUID.randomUUID(),
                supplierId = UUID.randomUUID(),
                name = "Vinho tinto",
                packageType = PackageType.UNIT,
                unitsPerPackage = 6,
            )
        }.isInstanceOf<IllegalArgumentException>()
    }
}
