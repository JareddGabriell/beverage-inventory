package app.beverageinventory.domain

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

class OrderMessageTest {

    /** The approved template (docs/decisions-and-roadmap.md, Suggested order), as in strings.xml. */
    private val texts = OrderMessageTexts(
        header = "Olá! Segue o pedido de bebidas do restaurante (%1\$s):",
        itemLine = "• %1\$s: %2\$d un",
        closing = "Obrigado!",
    )

    private val saoPaulo = ZoneId.of("America/Sao_Paulo")

    private fun clockAt(instant: String) = Clock.fixed(Instant.parse(instant), saoPaulo)

    private val message = OrderMessage(texts, clockAt("2026-12-24T15:00:00Z"))

    private val supplier = Supplier(id = UUID.randomUUID(), name = "Distribuidora Exemplo", whatsapp = null)

    private fun item(name: String, unitsPerPackage: Int, packages: Int) = OrderItem(
        product = Product(
            id = UUID.randomUUID(),
            supplierId = supplier.id,
            name = name,
            packageType = PackageType.BOX,
            unitsPerPackage = unitsPerPackage,
            stockLevels = StockLevels(minimum = 10, target = 30),
        ),
        countedUnits = 0,
        packages = packages,
    )

    private val water = item("Agua sem gas 500 ml", unitsPerPackage = 12, packages = 3)
    private val juice = item("Suco de uva 1 l", unitsPerPackage = 6, packages = 1)
    private val order = SupplierOrder(supplier, listOf(water, juice))

    @Test
    fun `the message follows the approved template`() {
        assertThat(message.textOf(order)).isEqualTo(
            "Olá! Segue o pedido de bebidas do restaurante (24/12/2026):\n" +
                "• Agua sem gas 500 ml: 36 un\n" +
                "• Suco de uva 1 l: 6 un\n" +
                "Obrigado!",
        )
    }

    @Test
    fun `the date is the day in the zone of the clock`() {
        // 01:00 UTC on the 25th is still the 24th in Sao Paulo (UTC-3).
        val late = OrderMessage(texts, clockAt("2026-12-25T01:00:00Z"))

        assertThat(late.textOf(order).lines().first())
            .isEqualTo("Olá! Segue o pedido de bebidas do restaurante (24/12/2026):")
    }

    @Test
    fun `the day and the month have two digits`() {
        val march = OrderMessage(texts, clockAt("2027-03-05T15:00:00Z"))

        assertThat(march.textOf(order).lines().first())
            .isEqualTo("Olá! Segue o pedido de bebidas do restaurante (05/03/2027):")
    }

    @Test
    fun `an adjusted quantity replaces the suggested packages`() {
        val text = message.textOf(order, adjustedPackages = mapOf(water.product.id to 1))

        assertThat(text).isEqualTo(
            "Olá! Segue o pedido de bebidas do restaurante (24/12/2026):\n" +
                "• Agua sem gas 500 ml: 12 un\n" +
                "• Suco de uva 1 l: 6 un\n" +
                "Obrigado!",
        )
    }

    @Test
    fun `an item adjusted to zero is left out of the text`() {
        val text = message.textOf(order, adjustedPackages = mapOf(water.product.id to 0))

        assertThat(text).isEqualTo(
            "Olá! Segue o pedido de bebidas do restaurante (24/12/2026):\n" +
                "• Suco de uva 1 l: 6 un\n" +
                "Obrigado!",
        )
    }

    @Test
    fun `an item of zero packages is left out of the text`() {
        // SuggestedOrder never builds one, but OrderItem is public: the text still leaves it out.
        val none = SupplierOrder(supplier, listOf(item("Agua tonica lata", unitsPerPackage = 6, packages = 0), juice))

        assertThat(message.textOf(none)).isEqualTo(
            "Olá! Segue o pedido de bebidas do restaurante (24/12/2026):\n" +
                "• Suco de uva 1 l: 6 un\n" +
                "Obrigado!",
        )
    }

    @Test
    fun `a large adjusted quantity does not overflow the total in units`() {
        val text = message.textOf(order, adjustedPackages = mapOf(juice.product.id to Int.MAX_VALUE))

        assertThat(text.lines()).containsExactly(
            "Olá! Segue o pedido de bebidas do restaurante (24/12/2026):",
            "• Agua sem gas 500 ml: 36 un",
            "• Suco de uva 1 l: 12884901882 un",
            "Obrigado!",
        )
    }

    @Test
    fun `a negative adjusted quantity is rejected`() {
        assertFailure { message.textOf(order, adjustedPackages = mapOf(water.product.id to -1)) }
            .isInstanceOf<IllegalArgumentException>()
    }
}
