package app.beverageinventory.domain;

import static app.beverageinventory.domain.RefreshTokenRotation.Outcome.REFUSE;
import static app.beverageinventory.domain.RefreshTokenRotation.Outcome.REVOKE_FAMILY;
import static app.beverageinventory.domain.RefreshTokenRotation.Outcome.ROTATE;
import static app.beverageinventory.domain.RefreshTokenRotation.Outcome.ROTATE_AGAIN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import app.beverageinventory.domain.RefreshTokenRotation.PresentedToken;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * The refresh token rules of #48: each token is valid for 30 days from its own
 * issue, rotates on every use, and a use after rotation revokes the family
 * (decided on the issue, 2026-12-23), except within 60 seconds of the
 * rotation, when the token is rotated again (changed on the issue, 2026-12-23).
 */
class RefreshTokenRotationTest {

    private static final Duration LIFETIME = Duration.ofDays(30);
    private static final Instant ISSUED = Instant.parse("2026-12-23T10:00:00Z");
    private static final Instant EXPIRES = ISSUED.plus(LIFETIME);
    private static final Duration GRACE = Duration.ofSeconds(60);
    private static final Instant USED = ISSUED.plus(Duration.ofDays(1));

    private final RefreshTokenRotation rotation = new RefreshTokenRotation(LIFETIME, GRACE);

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
    void aTokenUsedAgainAfterTheGraceWindowRevokesTheFamily() {
        PresentedToken used = new PresentedToken(EXPIRES, USED, false, true);

        assertThat(rotation.decide(used, USED.plus(GRACE).plusMillis(1))).isEqualTo(REVOKE_FAMILY);
    }

    @Test
    void aTokenPresentedAgainWithinTheGraceWindowIsRotatedAgain() {
        PresentedToken used = new PresentedToken(EXPIRES, USED, false, true);

        assertThat(rotation.decide(used, USED.plusSeconds(30))).isEqualTo(ROTATE_AGAIN);
    }

    @Test
    void theGraceWindowIncludesItsLastInstant() {
        PresentedToken used = new PresentedToken(EXPIRES, USED, false, true);

        assertThat(rotation.decide(used, USED.plus(GRACE))).isEqualTo(ROTATE_AGAIN);
    }

    @Test
    void aTokenPresentedAgainAtOnceIsRotatedAgain() {
        PresentedToken used = new PresentedToken(EXPIRES, USED, false, true);

        assertThat(rotation.decide(used, USED)).isEqualTo(ROTATE_AGAIN);
    }

    @Test
    void withinTheGraceWindowADeactivatedUserStillRevokesTheFamily() {
        PresentedToken usedByInactive = new PresentedToken(EXPIRES, USED, false, false);

        assertThat(rotation.decide(usedByInactive, USED.plusSeconds(30))).isEqualTo(REVOKE_FAMILY);
    }

    @Test
    void withinTheGraceWindowARevokedFamilyIsRefused() {
        PresentedToken usedAndRevoked = new PresentedToken(EXPIRES, USED, true, true);

        assertThat(rotation.decide(usedAndRevoked, USED.plusSeconds(30))).isEqualTo(REFUSE);
    }

    @Test
    void withoutAGraceWindowEveryReuseRevokesTheFamily() {
        RefreshTokenRotation strict = new RefreshTokenRotation(LIFETIME, Duration.ZERO);
        PresentedToken used = new PresentedToken(EXPIRES, USED, false, true);

        assertThat(strict.decide(used, USED.plusMillis(1))).isEqualTo(REVOKE_FAMILY);
    }

    @Test
    void rejectsANegativeGraceWindow() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new RefreshTokenRotation(LIFETIME, Duration.ofSeconds(-1)));
    }

    @Test
    void anExpiredTokenUsedAgainStillRevokesTheFamily() {
        PresentedToken used = new PresentedToken(EXPIRES, EXPIRES.minus(GRACE), false, true);

        assertThat(rotation.decide(used, EXPIRES.plusSeconds(1))).isEqualTo(REVOKE_FAMILY);
    }

    @Test
    void aTokenOfARevokedFamilyIsRefused() {
        PresentedToken revoked = new PresentedToken(EXPIRES, null, true, true);

        assertThat(rotation.decide(revoked, ISSUED.plusSeconds(1))).isEqualTo(REFUSE);
    }

    @Test
    void aUsedTokenOfARevokedFamilyIsRefusedWithoutRevokingAgain() {
        PresentedToken usedAndRevoked = new PresentedToken(EXPIRES, ISSUED, true, true);

        assertThat(rotation.decide(usedAndRevoked, ISSUED.plusSeconds(1))).isEqualTo(REFUSE);
    }

    @Test
    void aTokenOfADeactivatedUserIsRefused() {
        PresentedToken inactive = new PresentedToken(EXPIRES, null, false, false);

        assertThat(rotation.decide(inactive, ISSUED.plusSeconds(1))).isEqualTo(REFUSE);
    }

    @Test
    void aReusedTokenOfADeactivatedUserStillRevokesTheFamily() {
        PresentedToken reusedInactive = new PresentedToken(EXPIRES, ISSUED, false, false);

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
        assertThatIllegalArgumentException().isThrownBy(() -> new RefreshTokenRotation(Duration.ZERO, GRACE));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new RefreshTokenRotation(Duration.ofDays(-1), GRACE));
    }

    private static PresentedToken token() {
        return new PresentedToken(EXPIRES, null, false, true);
    }
}
