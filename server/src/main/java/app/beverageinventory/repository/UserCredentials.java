package app.beverageinventory.repository;

import java.util.UUID;

/**
 * What login needs to know about a user: the public id and role for the
 * token, whether the account is active, and the bcrypt hash of the password.
 */
public record UserCredentials(UUID id, String role, boolean active, String passwordHash) {

    /** Leaves the password hash out, so a log line or an exception message cannot carry it (security.md). */
    @Override
    public String toString() {
        return "UserCredentials[id=" + id + ", role=" + role + ", active=" + active + "]";
    }
}
