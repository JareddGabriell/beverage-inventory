package app.beverageinventory.domain;

import static app.beverageinventory.domain.RefreshTokenRotation.Outcome.REFUSE;
import static app.beverageinventory.domain.RefreshTokenRotation.Outcome.REVOKE_FAMILY;
import static app.beverageinventory.domain.RefreshTokenRotation.Outcome.ROTATE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import app.beverageinventory.domain.RefreshTokenRotation.PresentedToken;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * The refresh token rules of #48: each token is valid for 30 days from its own
 * issue, rotates on every use, and a use after rotation revokes the family
 * (decided on the issue, 2026-12-23).
 */
class RefreshTokenRotationTest {

    private static final Duration LIFETIME = Duration.ofDays(30);
    private static final Instant ISSUED = Instant.parse("2026-12-23T10:00:00Z");
    private static final Instant EXPIRES = ISSUED.plus(LIFETIME);

    private final RefreshTokenRotation rotation = new RefreshTokenRotation(LIFETIME);

    @Test
    void anUnusedTokenRotates() {
        assertThat(rotation.decide(token(), ISSUED.plusSeconds(1))).isEqualTo(ROTATE);
    }

    @Test
    void aTokenRotatesUntilJustBeforeItExpires() {
        assertThat(rotation.decide(token(), EXPIRES.minusMillis(1))).isEqualTo(ROTATE);
    }

    @Test
    void anExpiredTokenIsRefused() {
        assertThat(rotation.decide(token(), EXPIRES)).isEqualTo(REFUSE);
    }

    @Test
    void aTokenUsedAgainAfterRotationRevokesTheFamily() {
        PresentedToken used = new PresentedToken(EXPIRES, true, false, true);

        assertThat(rotation.decide(used, ISSUED.plusSeconds(60))).isEqualTo(REVOKE_FAMILY);
    }

    @Test
    void anExpiredTokenUsedAgainStillRevokesTheFamily() {
        PresentedToken used = new PresentedToken(EXPIRES, true, false, true);

        assertThat(rotation.decide(used, EXPIRES.plusSeconds(1))).isEqualTo(REVOKE_FAMILY);
    }

    @Test
    void aTokenOfARevokedFamilyIsRefused() {
        PresentedToken revoked = new PresentedToken(EXPIRES, false, true, true);

        assertThat(rotation.decide(revoked, ISSUED.plusSeconds(1))).isEqualTo(REFUSE);
    }

    @Test
    void aUsedTokenOfARevokedFamilyIsRefusedWithoutRevokingAgain() {
        PresentedToken usedAndRevoked = new PresentedToken(EXPIRES, true, true, true);

        assertThat(rotation.decide(usedAndRevoked, ISSUED.plusSeconds(1))).isEqualTo(REFUSE);
    }

    @Test
    void aTokenOfADeactivatedUserIsRefused() {
        PresentedToken inactive = new PresentedToken(EXPIRES, false, false, false);

        assertThat(rotation.decide(inactive, ISSUED.plusSeconds(1))).isEqualTo(REFUSE);
    }

    @Test
    void aReusedTokenOfADeactivatedUserStillRevokesTheFamily() {
        PresentedToken reusedInactive = new PresentedToken(EXPIRES, true, false, false);

        assertThat(rotation.decide(reusedInactive, ISSUED.plusSeconds(1))).isEqualTo(REVOKE_FAMILY);
    }

    @Test
    void aNewTokenExpiresOneLifetimeAfterItsIssue() {
        Instant refreshedAt = ISSUED.plus(Duration.ofDays(20));

        assertThat(rotation.expiresAt(refreshedAt)).isEqualTo(refreshedAt.plus(LIFETIME));
    }

    @Test
    void theLifetimeIsKept() {
        assertThat(rotation.lifetime()).isEqualTo(LIFETIME);
    }

    @Test
    void rejectsALifetimeThatIsNotPositive() {
        assertThatIllegalArgumentException().isThrownBy(() -> new RefreshTokenRotation(Duration.ZERO));
        assertThatIllegalArgumentException().isThrownBy(() -> new RefreshTokenRotation(Duration.ofDays(-1)));
    }

    private static PresentedToken token() {
        return new PresentedToken(EXPIRES, false, false, true);
    }
}
