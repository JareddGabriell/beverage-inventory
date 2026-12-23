package app.beverageinventory.repository;

import java.time.Instant;
import java.util.UUID;

/** A row of manager_sign_up (V3): the manager-to-be, with bcrypt hashes of the password and the email code. */
public record PendingSignUp(UUID id, String name, String email, String username, String passwordHash,
        String codeHash, Instant startedAt, Instant expiresAt, int attempts) {

    /** Leaves the personal data and the hashes out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "PendingSignUp[id=" + id + "]";
    }
}
