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

    /** A line of the user directory: never the username, email, role or password (#58). */
    record User(PullCursor position, UUID id, String name, boolean active) implements PulledChange {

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
            int unitsPerPackage, Integer minStock, Integer targetStock, Instant updatedAt, Instant deletedAt)
            implements PulledChange {

        @Override
        public String toString() {
            return "Product[id=" + id + ", supplierId=" + supplierId + ", updatedAt=" + updatedAt + "]";
        }
    }

    record Count(PullCursor position, UUID id, UUID supplierId, UUID authorId, Instant countedAt, List<Line> lines)
            implements PulledChange {

        public Count {
            lines = List.copyOf(lines);
        }

        @Override
        public String toString() {
            return "Count[id=" + id + ", supplierId=" + supplierId + ", lines=" + lines.size() + "]";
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
