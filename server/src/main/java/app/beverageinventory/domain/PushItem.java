package app.beverageinventory.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One item of a POST /sync/push batch (#57), read from the JSON the app keeps
 * in its outbox (android/.../OutboxPayloads.kt). An item that cannot be read
 * is {@link Malformed}, so it gets its own result instead of refusing the batch.
 *
 * <p>The texts can hold personal data, such as a supplier's WhatsApp number:
 * every toString leaves them out (security.md).
 */
public sealed interface PushItem {

    /** The type as the client sent it: SUPPLIER, PRODUCT, COUNT, or anything for a malformed item. */
    String type();

    /** The id as the client sent it, for the result; null when there was none. */
    String idText();

    record Supplier(UUID id, String name, String whatsapp, String notes, Instant updatedAt, Instant deletedAt)
            implements PushItem {

        @Override
        public String type() {
            return "SUPPLIER";
        }

        @Override
        public String idText() {
            return id.toString();
        }

        @Override
        public String toString() {
            return "Supplier[id=" + id + ", updatedAt=" + updatedAt + ", deletedAt=" + deletedAt + "]";
        }
    }

    record Product(UUID id, UUID supplierId, String name, String description, PackageType packageType,
            int unitsPerPackage, Integer minStock, Integer targetStock, Instant updatedAt, Instant deletedAt)
            implements PushItem {

        @Override
        public String type() {
            return "PRODUCT";
        }

        @Override
        public String idText() {
            return id.toString();
        }

        @Override
        public String toString() {
            return "Product[id=" + id + ", supplierId=" + supplierId + ", updatedAt=" + updatedAt + "]";
        }
    }

    /** A count of the whole stock (#118): its products can be of any supplier. */
    record Count(UUID id, UUID authorId, Instant countedAt, List<Line> lines) implements PushItem {

        public Count {
            lines = List.copyOf(lines);
        }

        @Override
        public String type() {
            return "COUNT";
        }

        @Override
        public String idText() {
            return id.toString();
        }

        @Override
        public String toString() {
            return "Count[id=" + id + ", lines=" + lines.size() + "]";
        }
    }

    /** One line of a count: a product and its quantity in units. */
    record Line(UUID id, UUID productId, int quantity, String note) {

        @Override
        public String toString() {
            return "Line[id=" + id + ", productId=" + productId + "]";
        }
    }

    record Malformed(String type, String idText) implements PushItem {
    }
}
