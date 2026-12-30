package app.beverageinventory.repository;

import java.time.Instant;
import java.util.UUID;

/**
 * A row of staff_sign_up (V9): the staff member-to-be of a new-staff invite,
 * with bcrypt hashes of the password and the email code.
 */
public record PendingStaffSignUp(UUID inviteId, UUID id, String username, String email, String passwordHash,
        String codeHash, Instant startedAt, Instant expiresAt, int attempts) {

    /** Leaves the personal data and the hashes out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "PendingStaffSignUp[inviteId=" + inviteId + ", id=" + id + "]";
    }
}
