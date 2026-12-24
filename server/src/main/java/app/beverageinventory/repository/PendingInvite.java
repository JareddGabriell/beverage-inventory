package app.beverageinventory.repository;

import java.time.Instant;
import java.util.UUID;

/**
 * A staff invite (#52) after an attempt was counted on it. {@code staffId},
 * {@code staffName} and {@code staffUsername} are null for a new-staff invite
 * and name the staff member of a reset invite.
 */
public record PendingInvite(UUID id, String secretHash, Instant expiresAt, UUID staffId, String staffName,
        String staffUsername) {

    /** Leaves the hash and the personal data out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "PendingInvite[id=" + id + ", staffId=" + staffId + "]";
    }
}
