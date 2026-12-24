package app.beverageinventory.domain

import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * The user-facing texts of an order message, as format strings. They live in
 * the app's `strings.xml` (pt-BR) and are passed in, so this module holds no
 * user-facing text.
 *
 * @property header the first line; `%1$s` is the date, dd/mm/yyyy
 * @property itemLine one line per item; `%1$s` is the product name, `%2$d` the total in units
 * @property closing the last line
 */
data class OrderMessageTexts(val header: String, val itemLine: String, val closing: String)

/** Builds the WhatsApp text of a [SupplierOrder], dated by [clock] in its zone. */
class OrderMessage(private val texts: OrderMessageTexts, private val clock: Clock) {

    /**
     * Returns the text of [order].
     *
     * @param adjustedPackages packages that replace the suggested ones, by product id
     */
    fun textOf(order: SupplierOrder, adjustedPackages: Map<UUID, Int> = emptyMap()): String {
        for (packages in adjustedPackages.values) {
            require(packages >= 0) { "adjusted packages must not be negative" }
        }
        val date = LocalDate.now(clock).format(DATE)
        val itemLines = order.items.mapNotNull { item ->
            val packages = adjustedPackages[item.product.id] ?: item.packages
            if (packages == 0) {
                null
            } else {
                texts.itemLine.formatRoot(item.product.name, packages.toLong() * item.product.unitsPerPackage)
            }
        }
        return (listOf(texts.header.formatRoot(date)) + itemLines + texts.closing).joinToString("\n")
    }

    // Locale.ROOT: ASCII digits and no grouping, whatever the device locale.
    // LANDMINE: not named formatted. String.formatted is a JDK 15 member, which
    // Kotlin prefers to an extension, and Android has it only from API 34.
    private fun String.formatRoot(vararg args: Any): String = String.format(Locale.ROOT, this, *args)

    private companion object {
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT)
    }
}
