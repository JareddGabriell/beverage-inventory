package app.beverageinventory.service.auth;

import app.beverageinventory.domain.RefreshTokenRotation;
import app.beverageinventory.domain.RefreshTokenRotation.PresentedToken;
import app.beverageinventory.repository.RefreshTokenRepository;
import app.beverageinventory.repository.StoredRefreshToken;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * Refresh token families (#48): a login starts one, each refresh rotates its
 * token, and a reuse or a logout revokes it (domain.RefreshTokenRotation).
 * Log lines name families and users by their ids, never a token.
 */
@ApplicationScoped
public class SessionService {

    /** Each refresh token is valid for 30 days from its own issue (decided on #48, 2026-12-23). */
    static final Duration REFRESH_LIFETIME = Duration.ofDays(30);

    /**
     * How long after its rotation a refresh token may be presented again and
     * be rotated again instead of revoking its family (changed on #48, 2026-12-23).
     */
    static final Duration REUSE_GRACE = Duration.ofSeconds(60);

    private static final Logger LOG = Logger.getLogger(SessionService.class);

    private final RefreshTokenRepository repository;
    private final AccessTokens accessTokens;
    private final Clock clock;
    private final RefreshTokenRotation rotation = new RefreshTokenRotation(REFRESH_LIFETIME, REUSE_GRACE);

    SessionService(RefreshTokenRepository repository, AccessTokens accessTokens, Clock clock) {
        this.repository = repository;
        this.accessTokens = accessTokens;
        this.clock = clock;
    }

    /** Starts a family for a user who just signed in, and issues both tokens. */
    public IssuedTokens start(SignedInUser user) {
        Instant now = clock.instant();
        String refreshToken = RefreshTokens.generate();
        repository.startFamily(user.id(), RefreshTokens.hash(refreshToken), now, rotation.expiresAt(now));
        return new IssuedTokens(accessTokens.issue(user.id(), user.role()), refreshToken, rotation.lifetime(), user);
    }

    /**
     * Retires the refresh token and issues the next one with a new access token.
     *
     * @throws RefreshRefusedException when the token cannot be used, whatever the reason
     */
    public IssuedTokens refresh(String refreshToken) {
        Instant now = clock.instant();
        Optional<StoredRefreshToken> found = repository.find(RefreshTokens.hash(refreshToken));
        if (found.isEmpty()) {
            LOG.info("Refresh refused: unknown refresh token");
            throw new RefreshRefusedException();
        }
        return apply(found.get(), refreshToken, now, true);
    }

    private IssuedTokens apply(StoredRefreshToken token, String refreshToken, Instant now, boolean firstRead) {
        PresentedToken presented =
                new PresentedToken(token.expiresAt(), token.usedAt(), token.familyRevoked(), token.userActive());
        return switch (rotation.decide(presented, now)) {
            case REFUSE -> throw refused(token);
            case REVOKE_FAMILY -> throw reused(token, now);
            case ROTATE_AGAIN -> rotateAgain(token, now);
            case ROTATE -> {
                if (!firstRead) {
                    throw reused(token, now);
                }
                yield rotate(token, refreshToken, now);
            }
        };
    }

    /** Revokes the family of the token. An unknown or already revoked token changes nothing. */
    public void logout(String refreshToken) {
        Optional<StoredRefreshToken> found = repository.find(RefreshTokens.hash(refreshToken));
        if (found.isEmpty()) {
            LOG.info("Logout with an unknown refresh token");
            return;
        }
        repository.revokeFamily(found.get().familyId(), clock.instant());
        LOG.infof("Logout revoked family %s of user %s", found.get().familyId(), found.get().userId());
    }

    private IssuedTokens rotate(StoredRefreshToken token, String refreshToken, Instant now) {
        String next = RefreshTokens.generate();
        if (!repository.rotate(token, RefreshTokens.hash(next), now, rotation.expiresAt(now))) {
            // Another refresh with the same token won between the read and the
            // update, or the family was revoked: decide again on what it left.
            // A second ROTATE cannot happen then; apply treats it as a reuse.
            StoredRefreshToken current = repository.find(RefreshTokens.hash(refreshToken)).orElseThrow();
            return apply(current, refreshToken, now, false);
        }
        LOG.infof("Refresh token rotated for family %s of user %s", token.familyId(), token.userId());
        return issued(token, next);
    }

    private IssuedTokens rotateAgain(StoredRefreshToken token, Instant now) {
        String next = RefreshTokens.generate();
        if (!repository.issueAgain(token, RefreshTokens.hash(next), now, rotation.expiresAt(now))) {
            throw refused(token);
        }
        LOG.infof("Refresh token presented again within the grace window: family %s of user %s,"
                + " another token issued", token.familyId(), token.userId());
        return issued(token, next);
    }

    private IssuedTokens issued(StoredRefreshToken token, String nextRefreshToken) {
        return new IssuedTokens(accessTokens.issue(token.userId(), token.role()), nextRefreshToken,
                rotation.lifetime(), new SignedInUser(token.userId(), token.userName(), token.role()));
    }

    private static RefreshRefusedException refused(StoredRefreshToken token) {
        LOG.infof("Refresh refused for family %s of user %s: expired, revoked or inactive user",
                token.familyId(), token.userId());
        return new RefreshRefusedException();
    }

    private RefreshRefusedException reused(StoredRefreshToken token, Instant now) {
        repository.revokeFamily(token.familyId(), now);
        LOG.warnf("Refresh token reused: family %s of user %s revoked", token.familyId(), token.userId());
        return new RefreshRefusedException();
    }
}
