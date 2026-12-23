package app.beverageinventory.repository;

import java.time.Instant;
import java.util.UUID;

/**
 * A stored refresh token with the state of its family and user, as a
 * refresh needs it. It holds no token and no hash. {@code usedAt} is null
 * while the token is unused.
 */
public record StoredRefreshToken(
        UUID id,
        UUID familyId,
        UUID userId,
        String role,
        boolean userActive,
        Instant expiresAt,
        Instant usedAt,
        boolean familyRevoked) {
}
