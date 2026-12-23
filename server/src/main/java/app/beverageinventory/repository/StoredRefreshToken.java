package app.beverageinventory.repository;

import java.time.Instant;
import java.util.UUID;

/**
 * A stored refresh token with the state of its family and user, as a
 * refresh needs it. It holds no token and no hash.
 */
public record StoredRefreshToken(
        UUID id,
        UUID familyId,
        UUID userId,
        String role,
        boolean userActive,
        Instant expiresAt,
        boolean used,
        boolean familyRevoked) {
}
