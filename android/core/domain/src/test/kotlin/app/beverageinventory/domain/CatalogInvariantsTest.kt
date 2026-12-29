package app.beverageinventory.domain

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import org.junit.jupiter.api.Test
import java.util.UUID

/** The catalog rules of V1 (product_*_check), repeated in the domain types. */
class CatalogInvariantsTest {

    @Test
    fun `a minimum equal to the target is accepted`() {
        assertThat(StockLevels(minimum = 0, target = 0)).isEqualTo(StockLevels(0, 0))
    }

    @Test
    fun `a negative minimum is rejected`() {
        assertFailure { StockLevels(minimum = -1, target = 10) }.isInstanceOf<IllegalArgumentException>()
    }

    @Test
    fun `a minimum above the target is rejected`() {
        assertFailure { StockLevels(minimum = 11, target = 10) }.isInstanceOf<IllegalArgumentException>()
    }

    @Test
    fun `a product holds at least one unit per package`() {
        assertFailure {
            Product(
                id = UUID.randomUUID(),
                supplierId = UUID.randomUUID(),
                name = "Agua sem gas 500 ml",
                packageType = PackageType.BOX,
                unitsPerPackage = 0,
                stockLevels = null,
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
                stockLevels = null,
            )
        }.isInstanceOf<IllegalArgumentException>()
    }
}
