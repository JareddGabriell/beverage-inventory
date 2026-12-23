package app.beverageinventory.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * The state machine of a refresh token family (#48). A login starts a
 * family; each refresh retires the presented token and issues the next one,
 * valid for {@code lifetime} from its own issue, so every refresh extends the
 * session (decided on the issue, 2026-12-23).
 *
 * <p>A token that was already rotated and is presented again was copied, or
 * the client lost track of it: the whole family is revoked (security.md),
 * whoever presents it. That includes the loser of two concurrent refreshes
 * with one token, so the app must serialize its refreshes.
 */
public final class RefreshTokenRotation {

    /** What to do with a presented refresh token. */
    public enum Outcome {
        /** Retire the token and issue the next one of its family. */
        ROTATE,
        /** The token was used before: revoke its family and refuse. */
        REVOKE_FAMILY,
        /** Refuse: expired, revoked family or deactivated user. */
        REFUSE
    }

    /**
     * The stored state of a presented token.
     *
     * @param expiresAt     the end of its own lifetime
     * @param used          whether it was already rotated
     * @param familyRevoked whether its family was revoked (reuse or logout)
     * @param userActive    whether the user of the family is still active
     */
    public record PresentedToken(Instant expiresAt, boolean used, boolean familyRevoked, boolean userActive) {
    }

    private final Duration lifetime;

    public RefreshTokenRotation(Duration lifetime) {
        if (lifetime.isNegative() || lifetime.isZero()) {
            throw new IllegalArgumentException("lifetime must be positive");
        }
        this.lifetime = lifetime;
    }

    /**
     * Decides what a refresh with this token does at {@code now}. A revoked
     * family refuses everything; then a reuse revokes the family, even when the
     * token has expired since or its user was deactivated.
     */
    public Outcome decide(PresentedToken token, Instant now) {
        if (token.familyRevoked()) {
            return Outcome.REFUSE;
        }
        if (token.used()) {
            return Outcome.REVOKE_FAMILY;
        }
        if (!now.isBefore(token.expiresAt()) || !token.userActive()) {
            return Outcome.REFUSE;
        }
        return Outcome.ROTATE;
    }

    /** When a token issued at {@code issuedAt} expires. */
    public Instant expiresAt(Instant issuedAt) {
        return issuedAt.plus(lifetime);
    }

    public Duration lifetime() {
        return lifetime;
    }
}
