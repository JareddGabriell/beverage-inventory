package app.beverageinventory.api.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A username and a password. Both lengths are bounded: every username tried
 * is kept in memory for the lock time (domain.LoginAttempts), and bcrypt
 * reads only the first 72 bytes of a password.
 */
public record LoginRequest(
        @NotBlank @Size(max = 100) String username,
        @NotBlank @Size(max = 128) String password) {

    /** Leaves the username and the password out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "LoginRequest[]";
    }
}
