package app.beverageinventory.repository;

import java.time.Instant;

/** The stored version of a supplier or product: its updated_at, and its deleted_at or null. */
public record StoredVersion(Instant updatedAt, Instant deletedAt) {

    public boolean deleted() {
        return deletedAt != null;
    }
}
