package app.beverageinventory.domain;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The field rules of pushed items (#57): the rules of the V1 and V7 constraints,
 * checked before the database, so each broken one has its own reason, and
 * bounds on free text, which the database leaves open.
 */
public final class PushRules {

    /** The longest name of a supplier or product. */
    public static final int MAX_NAME = 200;
    /** The longest supplier WhatsApp number, as typed. */
    public static final int MAX_WHATSAPP = 32;
    /** The longest free text: supplier notes, product description, count line note. */
    public static final int MAX_TEXT = 2000;

    /** One line of a count, for the rules that span lines. */
    public record CountLine(UUID productId, int quantity, String note) {
    }

    private PushRules() {
    }

    public static Optional<PushReason> supplier(String name, String whatsapp, String notes) {
        if (isBlank(name)) {
            return Optional.of(PushReason.NAME_REQUIRED);
        }
        if (longerThan(name, MAX_NAME) || longerThan(whatsapp, MAX_WHATSAPP) || longerThan(notes, MAX_TEXT)) {
            return Optional.of(PushReason.TEXT_TOO_LONG);
        }
        return Optional.empty();
    }

    public static Optional<PushReason> product(String name, String description, PackageType packageType,
            int unitsPerPackage, Integer minStock, Integer targetStock) {
        if (isBlank(name)) {
            return Optional.of(PushReason.NAME_REQUIRED);
        }
        if (longerThan(name, MAX_NAME) || longerThan(description, MAX_TEXT)) {
            return Optional.of(PushReason.TEXT_TOO_LONG);
        }
        if (unitsPerPackage < 1) {
            return Optional.of(PushReason.UNITS_PER_PACKAGE_BELOW_ONE);
        }
        if (!packageType.holds(unitsPerPackage)) {
            return Optional.of(PushReason.UNIT_HOLDS_ONE);
        }
        if ((minStock == null) != (targetStock == null)) {
            return Optional.of(PushReason.STOCK_PAIR_INCOMPLETE);
        }
        if (minStock != null && minStock < 0) {
            return Optional.of(PushReason.MIN_STOCK_NEGATIVE);
        }
        if (minStock != null && minStock > targetStock) {
            return Optional.of(PushReason.MIN_STOCK_ABOVE_TARGET);
        }
        return Optional.empty();
    }

    public static Optional<PushReason> count(List<CountLine> lines) {
        if (lines.isEmpty()) {
            return Optional.of(PushReason.NO_ITEMS);
        }
        Set<UUID> products = new HashSet<>();
        for (CountLine line : lines) {
            if (line.quantity() < 0) {
                return Optional.of(PushReason.QUANTITY_NEGATIVE);
            }
            if (longerThan(line.note(), MAX_TEXT)) {
                return Optional.of(PushReason.TEXT_TOO_LONG);
            }
            if (!products.add(line.productId())) {
                return Optional.of(PushReason.PRODUCT_REPEATED);
            }
        }
        return Optional.empty();
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static boolean longerThan(String text, int max) {
        return text != null && text.length() > max;
    }
}
