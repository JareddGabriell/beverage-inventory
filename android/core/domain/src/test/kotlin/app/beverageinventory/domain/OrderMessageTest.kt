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

    /** The approved template (docs/decisions-and-roadmap.md, Orders), as in strings.xml. */
    private val texts = OrderMessageTexts(
        header = "Olá! Segue o pedido de bebidas do restaurante (%1\$s):",
        itemLine = "• %1\$s: %2\$s",
        packages = "%1\$d %2\$s (%3\$d un)",
        units = "%1\$d un",
        names = mapOf(
            PackageType.BOX to PackageNames(one = "caixa", many = "caixas"),
            PackageType.BUNDLE to PackageNames(one = "fardo", many = "fardos"),
            PackageType.CRATE to PackageNames(one = "engradado", many = "engradados"),
        ),
        closing = "Obrigado!",
    )

    private val saoPaulo = ZoneId.of("America/Sao_Paulo")

    private fun clockAt(instant: String) = Clock.fixed(Instant.parse(instant), saoPaulo)

    private val message = OrderMessage(texts, clockAt("2026-12-24T15:00:00Z"))

    private val supplier = Supplier(id = UUID.randomUUID(), name = "Distribuidora Exemplo", whatsapp = null)

    private fun item(name: String, unitsPerPackage: Int, packages: Int, type: PackageType = PackageType.BOX) = OrderItem(
        product = Product(
            id = UUID.randomUUID(),
            supplierId = supplier.id,
            name = name,
            packageType = type,
            unitsPerPackage = unitsPerPackage,
            stockLevels = null,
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
                "• Agua sem gas 500 ml: 3 caixas (36 un)\n" +
                "• Suco de uva 1 l: 1 caixa (6 un)\n" +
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
    fun `the packages are named by their type and number, with the total in units`() {
        fun line(type: PackageType, packages: Int) = lineOf(item("Suco", unitsPerPackage = 12, packages = packages, type = type))

        assertThat(line(PackageType.BOX, packages = 1)).isEqualTo("• Suco: 1 caixa (12 un)")
        assertThat(line(PackageType.BOX, packages = 2)).isEqualTo("• Suco: 2 caixas (24 un)")
        assertThat(line(PackageType.BUNDLE, packages = 1)).isEqualTo("• Suco: 1 fardo (12 un)")
        assertThat(line(PackageType.BUNDLE, packages = 2)).isEqualTo("• Suco: 2 fardos (24 un)")
        assertThat(line(PackageType.CRATE, packages = 1)).isEqualTo("• Suco: 1 engradado (12 un)")
        assertThat(line(PackageType.CRATE, packages = 2)).isEqualTo("• Suco: 2 engradados (24 un)")
    }

    /** "5 unidades (5 un)" would say the same thing twice. */
    @Test
    fun `a product sold by the unit shows only the total`() {
        fun line(packages: Int) = lineOf(item("Vinho", unitsPerPackage = 1, packages = packages, type = PackageType.UNIT))

        assertThat(line(packages = 1)).isEqualTo("• Vinho: 1 un")
        assertThat(line(packages = 5)).isEqualTo("• Vinho: 5 un")
    }

    @Test
    fun `a package that holds a single unit is still named`() {
        assertThat(lineOf(item("Barril", unitsPerPackage = 1, packages = 2))).isEqualTo("• Barril: 2 caixas (2 un)")
    }

    @Test
    fun `a large number of packages does not overflow the total in units`() {
        assertThat(lineOf(item("Suco", unitsPerPackage = 6, packages = Int.MAX_VALUE)))
            .isEqualTo("• Suco: 2147483647 caixas (12884901882 un)")
    }

    @Test
    fun `the lines of an order do not have its date`() {
        assertThat(message.linesOf(order))
            .containsExactly("• Agua sem gas 500 ml: 3 caixas (36 un)", "• Suco de uva 1 l: 1 caixa (6 un)")
    }

    @Test
    fun `the texts must name every type that is a package`() {
        assertFailure { texts.copy(names = texts.names - PackageType.CRATE) }.isInstanceOf<IllegalArgumentException>()
    }

    private fun lineOf(item: OrderItem): String = message.linesOf(SupplierOrder(supplier, listOf(item))).single()
}
