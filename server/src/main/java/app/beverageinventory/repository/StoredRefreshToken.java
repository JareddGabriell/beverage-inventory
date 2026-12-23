package app.beverageinventory.repository;

import java.time.Instant;
import java.util.UUID;

/**
 * A stored refresh token with the state of its family and user, as a
 * refresh needs it, and the user's name for the app. It holds no token and no hash. {@code usedAt} is null
 * while the token is unused.
 */
public record StoredRefreshToken(
        UUID id,
        UUID familyId,
        UUID userId,
        String userName,
        String role,
        boolean userActive,
        Instant expiresAt,
        Instant usedAt,
        boolean familyRevoked) {

    /** Leaves the user's name out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "StoredRefreshToken[id=" + id + ", familyId=" + familyId + ", userId=" + userId + "]";
    }
}
