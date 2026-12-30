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

    /** The type as the client sent it: SUPPLIER, PRODUCT, SETTINGS, COUNT, COUNT_EDIT, ORDER, or anything for a malformed item. */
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
            int unitsPerPackage, Instant updatedAt, Instant deletedAt) implements PushItem {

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

    /**
     * A count of the whole stock (#118): its products can be of any supplier.
     *
     * @param startedAt when the count began, null in one queued before the reports (#133)
     * @param countedAt when it ended
     */
    record Count(UUID id, UUID authorId, Instant startedAt, Instant countedAt, List<Line> lines)
            implements PushItem {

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

    /**
     * A correction of one product of a count (#133). The count itself never changes.
     *
     * @param oldQuantity what the author saw, null for a product that the count did not have
     */
    record CountEdit(UUID id, UUID countId, UUID productId, UUID authorId, Integer oldQuantity, int newQuantity,
            Instant editedAt) implements PushItem {

        @Override
        public String type() {
            return "COUNT_EDIT";
        }

        @Override
        public String idText() {
            return id.toString();
        }

        @Override
        public String toString() {
            return "CountEdit[id=" + id + ", countId=" + countId + ", productId=" + productId + "]";
        }
    }

    /** The order of one supplier, made from a count, with the text that left for WhatsApp (#133). */
    record Order(UUID id, UUID countId, UUID supplierId, UUID authorId, Instant orderedAt, String message,
            List<OrderLine> lines) implements PushItem {

        public Order {
            lines = List.copyOf(lines);
        }

        @Override
        public String type() {
            return "ORDER";
        }

        @Override
        public String idText() {
            return id.toString();
        }

        @Override
        public String toString() {
            return "Order[id=" + id + ", countId=" + countId + ", lines=" + lines.size() + "]";
        }
    }

    /** The settings of the restaurant (#133): one record, {@link RestaurantSettings#ID}. */
    record Settings(String orderHeader, Instant updatedAt) implements PushItem {

        @Override
        public String type() {
            return "SETTINGS";
        }

        @Override
        public String idText() {
            return RestaurantSettings.ID.toString();
        }

        @Override
        public String toString() {
            return "Settings[updatedAt=" + updatedAt + "]";
        }
    }

    record Malformed(String type, String idText) implements PushItem {
    }
}
