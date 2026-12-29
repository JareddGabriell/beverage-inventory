package app.beverageinventory.domain

import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How a message names packages of one type: [one] of them ("caixa") or [many] ("caixas"). */
data class PackageNames(val one: String, val many: String)

/**
 * The user-facing texts of an order message, as format strings. They live in
 * the app's `strings.xml` (pt-BR) and are passed in, so this module holds no
 * user-facing text.
 *
 * @property header the first line; `%1$s` is the date, dd/mm/yyyy
 * @property itemLine one line per item; `%1$s` is the product name, `%2$s` how much of it
 * @property packages how much of a product sold in packages; `%1$d` is how many, `%2$s` their name, `%3$d` the total in units
 * @property units how much of a product sold by the unit; `%1$d` is the total in units
 * @property names the names of every package type but [PackageType.UNIT]
 * @property closing the last line
 */
data class OrderMessageTexts(
    val header: String,
    val itemLine: String,
    val packages: String,
    val units: String,
    val names: Map<PackageType, PackageNames>,
    val closing: String,
) {
    init {
        require(names.keys.containsAll(PackageType.entries - PackageType.UNIT)) { "every package needs its names" }
    }
}

/** Builds the WhatsApp text of a [SupplierOrder], dated by [clock] in its zone. */
class OrderMessage(private val texts: OrderMessageTexts, private val clock: Clock) {

    /** The text of [order]: the first line with the date of today, the [linesOf] it and the last line. */
    fun textOf(order: SupplierOrder): String {
        val date = LocalDate.now(clock).format(DATE)
        return (listOf(texts.header.formatRoot(date)) + linesOf(order) + texts.closing).joinToString("\n")
    }

    /** One line per item. They change only with the order, and not with the day. */
    fun linesOf(order: SupplierOrder): List<String> = order.items.map { item ->
        texts.itemLine.formatRoot(item.product.name, quantityOf(item))
    }

    /** "2 fardos (24 un)", or only "5 un" for a product sold by the unit, where the packages are the units. */
    private fun quantityOf(item: OrderItem): String {
        val units = item.packages.toLong() * item.product.unitsPerPackage
        val names = texts.names[item.product.packageType] ?: return texts.units.formatRoot(units)
        return texts.packages.formatRoot(item.packages, if (item.packages == 1) names.one else names.many, units)
    }

    // Locale.ROOT: ASCII digits and no grouping, whatever the device locale.
    // LANDMINE: not named formatted. String.formatted is a JDK 15 member, which
    // Kotlin prefers to an extension, and Android has it only from API 34.
    private fun String.formatRoot(vararg args: Any): String = String.format(Locale.ROOT, this, *args)

    private companion object {
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT)
    }
}
