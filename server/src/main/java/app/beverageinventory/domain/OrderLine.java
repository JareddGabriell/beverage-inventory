package app.beverageinventory.domain;

import java.util.UUID;

/** One product of an order, sold as it was at that moment: the product can change later (#133). */
public record OrderLine(UUID productId, int packages, PackageType packageType, int unitsPerPackage) {
}
