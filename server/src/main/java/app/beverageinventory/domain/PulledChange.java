package app.beverageinventory.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One change of a GET /sync/pull page (#58): the current version of a row,
 * at its position in the change order. A count comes with its items, which
 * the same transaction wrote.
 *
 * <p>The texts can hold personal data, such as a supplier's WhatsApp number:
 * every toString leaves them out (security.md).
 */
public sealed interface PulledChange {

    PullCursor position();

    UUID id();

    /** A line of the user directory: never the email, role or password (#58). */
    record User(PullCursor position, UUID id, String username, boolean active) implements PulledChange {

        @Override
        public String toString() {
            return "User[id=" + id + ", active=" + active + "]";
        }
    }

    record Supplier(PullCursor position, UUID id, String name, String whatsapp, String notes, Instant updatedAt,
            Instant deletedAt) implements PulledChange {

        @Override
        public String toString() {
            return "Supplier[id=" + id + ", updatedAt=" + updatedAt + ", deletedAt=" + deletedAt + "]";
        }
    }

    record Product(PullCursor position, UUID id, UUID supplierId, String name, String description,
            PackageType packageType, int unitsPerPackage, Instant updatedAt, Instant deletedAt)
            implements PulledChange {

        @Override
        public String toString() {
            return "Product[id=" + id + ", supplierId=" + supplierId + ", updatedAt=" + updatedAt + "]";
        }
    }

    /** The start is null for a count from before the reports (#133). */
    record Count(PullCursor position, UUID id, UUID authorId, Instant startedAt, Instant countedAt, List<Line> lines)
            implements PulledChange {

        public Count {
            lines = List.copyOf(lines);
        }

        @Override
        public String toString() {
            return "Count[id=" + id + ", lines=" + lines.size() + "]";
        }
    }

    /** An edit of a count (#133). The old quantity is null for a product that the count did not have. */
    record CountEdit(PullCursor position, UUID id, UUID countId, UUID productId, UUID authorId, Integer oldQuantity,
            int newQuantity, Instant editedAt) implements PulledChange {

        @Override
        public String toString() {
            return "CountEdit[id=" + id + ", countId=" + countId + ", productId=" + productId + "]";
        }
    }

    /** An order with its lines, by product (#133). */
    record Order(PullCursor position, UUID id, UUID countId, UUID supplierId, UUID authorId, Instant orderedAt,
            String message, List<OrderLine> lines) implements PulledChange {

        public Order {
            lines = List.copyOf(lines);
        }

        @Override
        public String toString() {
            return "Order[id=" + id + ", countId=" + countId + ", lines=" + lines.size() + "]";
        }
    }

    /** The settings of the restaurant (#133). */
    record Settings(PullCursor position, UUID id, String orderHeader, Instant updatedAt) implements PulledChange {

        @Override
        public String toString() {
            return "Settings[id=" + id + ", updatedAt=" + updatedAt + "]";
        }
    }

    /** An item of a count, in units. */
    record Line(UUID id, UUID productId, int quantity, String note) {

        @Override
        public String toString() {
            return "Line[id=" + id + ", productId=" + productId + ", quantity=" + quantity + "]";
        }
    }
}
