package app.beverageinventory.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * The state machine of a refresh token family (#48). A login starts a
 * family; each refresh retires the presented token and issues the next one,
 * valid for {@code lifetime} from its own issue, so every refresh extends the
 * session (decided on the issue, 2026-12-23).
 *
 * <p>A token that was already rotated and is presented again within
 * {@code grace} of its rotation is rotated again, if its family is not revoked
 * and its user is active: a retry after a lost response, or the second of two
 * concurrent refreshes, keeps the session (changed on #48, 2026-12-23).
 * Later than that, the token was copied or the client lost track of it: the
 * whole family is revoked (security.md), whoever presents it.
 *
 * <p>LANDMINE: within the grace window, a copy presented right after the
 * rightful client (or the other way round) gets a second live branch of the
 * family, and that branch is never seen as a reuse. The window trades that
 * for sessions that survive a bad connection; keep it short.
 */
public final class RefreshTokenRotation {

    /** What to do with a presented refresh token. */
    public enum Outcome {
        /** Retire the token and issue the next one of its family. */
        ROTATE,
        /**
         * The token was rotated within the grace window: issue another next
         * token of its family, and leave the token retired.
         */
        ROTATE_AGAIN,
        /** The token was used before: revoke its family and refuse. */
        REVOKE_FAMILY,
        /** Refuse: expired, revoked family or deactivated user. */
        REFUSE
    }

    /**
     * The stored state of a presented token.
     *
     * @param expiresAt     the end of its own lifetime
     * @param usedAt        when it was rotated, or null while it is unused
     * @param familyRevoked whether its family was revoked (reuse or logout)
     * @param userActive    whether the user of the family is still active
     */
    public record PresentedToken(Instant expiresAt, Instant usedAt, boolean familyRevoked, boolean userActive) {
    }

    private final Duration lifetime;
    private final Duration grace;

    /**
     * @param lifetime how long a token is valid from its issue
     * @param grace    how long after its rotation a token may be presented again
     *                 without revoking its family; zero makes every reuse revoke it
     */
    public RefreshTokenRotation(Duration lifetime, Duration grace) {
        if (lifetime.isNegative() || lifetime.isZero()) {
            throw new IllegalArgumentException("lifetime must be positive");
        }
        if (grace.isNegative()) {
            throw new IllegalArgumentException("grace must not be negative");
        }
        this.lifetime = lifetime;
        this.grace = grace;
    }

    /**
     * Decides what a refresh with this token does at {@code now}. A revoked
     * family refuses everything. A used token is rotated again up to and
     * including {@code grace} after its rotation, when its user is active;
     * otherwise its reuse revokes the family, even when the token has expired
     * since or its user was deactivated.
     */
    public Outcome decide(PresentedToken token, Instant now) {
        if (token.familyRevoked()) {
            return Outcome.REFUSE;
        }
        if (token.usedAt() != null) {
            boolean withinGrace = !now.isAfter(token.usedAt().plus(grace));
            return withinGrace && token.userActive() ? Outcome.ROTATE_AGAIN : Outcome.REVOKE_FAMILY;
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
