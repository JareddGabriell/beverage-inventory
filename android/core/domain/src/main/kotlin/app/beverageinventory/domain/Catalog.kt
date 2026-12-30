package app.beverageinventory.domain

import java.util.UUID

/** A supplier, as an order sees it. [whatsapp] is the number as typed, or null. */
data class Supplier(
    val id: UUID,
    val name: String,
    val whatsapp: String?,
    val isDeleted: Boolean = false,
)

/** A product of a supplier. */
data class Product(
    val id: UUID,
    val supplierId: UUID,
    val name: String,
    val packageType: PackageType,
    val unitsPerPackage: Int,
    val isDeleted: Boolean = false,
) {
    init {
        require(packageType.holds(unitsPerPackage)) { "unitsPerPackage does not fit the package type" }
    }
}
