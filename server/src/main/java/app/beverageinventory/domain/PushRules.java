package app.beverageinventory.domain;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The field rules of pushed items (#57): the rules of the V1, V7 and V8 constraints,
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

    /** The longest header of the order message, which the manager types (#133). */
    public static final int MAX_ORDER_HEADER = 500;
    /** The longest message of an order: far more than an order of every product of a supplier. */
    public static final int MAX_ORDER_MESSAGE = 50_000;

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
            int unitsPerPackage) {
        if (isBlank(name)) {
            return Optional.of(PushReason.NAME_REQUIRED);
        }
        if (longerThan(name, MAX_NAME) || longerThan(description, MAX_TEXT)) {
            return Optional.of(PushReason.TEXT_TOO_LONG);
        }
        return packaging(packageType, unitsPerPackage);
    }

    private static Optional<PushReason> packaging(PackageType packageType, int unitsPerPackage) {
        if (unitsPerPackage < 1) {
            return Optional.of(PushReason.UNITS_PER_PACKAGE_BELOW_ONE);
        }
        if (!packageType.holds(unitsPerPackage)) {
            return Optional.of(PushReason.UNIT_HOLDS_ONE);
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

    /** The start is null in a count queued before the reports (#133). */
    public static Optional<PushReason> countTimes(Instant startedAt, Instant countedAt) {
        return startedAt != null && startedAt.isAfter(countedAt)
                ? Optional.of(PushReason.STARTED_AFTER_END) : Optional.empty();
    }

    /** The old quantity is null for a product that the count did not have. */
    public static Optional<PushReason> countEdit(Integer oldQuantity, int newQuantity) {
        return newQuantity < 0 || (oldQuantity != null && oldQuantity < 0)
                ? Optional.of(PushReason.QUANTITY_NEGATIVE) : Optional.empty();
    }

    public static Optional<PushReason> order(String message, List<OrderLine> lines) {
        Optional<PushReason> text = requiredText(message, MAX_ORDER_MESSAGE);
        if (text.isPresent()) {
            return text;
        }
        if (lines.isEmpty()) {
            return Optional.of(PushReason.NO_ITEMS);
        }
        Set<UUID> products = new HashSet<>();
        for (OrderLine line : lines) {
            if (line.packages() < 1) {
                return Optional.of(PushReason.PACKAGES_BELOW_ONE);
            }
            Optional<PushReason> packaging = packaging(line.packageType(), line.unitsPerPackage());
            if (packaging.isPresent()) {
                return packaging;
            }
            if (!products.add(line.productId())) {
                return Optional.of(PushReason.PRODUCT_REPEATED);
            }
        }
        return Optional.empty();
    }

    public static Optional<PushReason> settings(String orderHeader) {
        return requiredText(orderHeader, MAX_ORDER_HEADER);
    }

    private static Optional<PushReason> requiredText(String text, int max) {
        if (isBlank(text)) {
            return Optional.of(PushReason.TEXT_REQUIRED);
        }
        return longerThan(text, max) ? Optional.of(PushReason.TEXT_TOO_LONG) : Optional.empty();
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static boolean longerThan(String text, int max) {
        return text != null && text.length() > max;
    }
}
