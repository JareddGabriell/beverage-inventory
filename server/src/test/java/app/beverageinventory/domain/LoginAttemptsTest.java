package app.beverageinventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The login attempt limit of #47: 5 failed logins in a row lock a username
 * for 15 minutes (decided on the issue, 2026-12-23).
 */
class LoginAttemptsTest {

    private static final int LIMIT = 5;
    private static final Duration LOCK = Duration.ofMinutes(15);

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-23T10:00:00Z"));
    private final LoginAttempts attempts = new LoginAttempts(clock, LIMIT, LOCK);

    @Test
    void theFirstAttemptMayGoOn() {
        assertThat(attempts.begin("ana")).isEmpty();
    }

    @Test
    void theFifthFailureLocksTheUsernameForTheLockTime() {
        fail("ana", LIMIT);

        assertThat(attempts.begin("ana")).contains(LOCK);
    }

    @Test
    void fourFailuresDoNotLock() {
        fail("ana", LIMIT - 1);

        assertThat(attempts.begin("ana")).as("the fifth attempt").isEmpty();
    }

    @Test
    void theLockCountsDown() {
        fail("ana", LIMIT);

        clock.advance(Duration.ofMinutes(10));

        assertThat(attempts.begin("ana")).contains(Duration.ofMinutes(5));
    }

    @Test
    void everyAttemptDuringTheLockIsRefused() {
        fail("ana", LIMIT);

        attempts.begin("ana");

        assertThat(attempts.begin("ana")).contains(LOCK);
    }

    @Test
    void anAttemptWhileLockedDoesNotExtendTheLock() {
        fail("ana", LIMIT);
        clock.advance(Duration.ofMinutes(10));
        attempts.begin("ana");

        clock.advance(Duration.ofMinutes(5));

        assertThat(attempts.begin("ana")).isEmpty();
    }

    @Test
    void theLockEndsAfterTheLockTime() {
        fail("ana", LIMIT);

        clock.advance(LOCK);

        assertThat(attempts.begin("ana")).isEmpty();
    }

    @Test
    void afterTheLockEndsTheCountStartsAgain() {
        fail("ana", LIMIT);
        clock.advance(LOCK);

        fail("ana", LIMIT - 1);

        assertThat(attempts.begin("ana")).as("the fifth attempt after the lock").isEmpty();
        assertThat(attempts.begin("ana")).as("the sixth attempt after the lock").contains(LOCK);
    }

    @Test
    void aSuccessResetsTheCount() {
        fail("ana", LIMIT - 1);
        attempts.begin("ana");
        attempts.succeeded("ana");

        fail("ana", LIMIT - 1);

        assertThat(attempts.begin("ana")).isEmpty();
    }

    @Test
    void aFifthAttemptThatSucceedsLeavesTheUsernameUnlocked() {
        fail("ana", LIMIT - 1);
        attempts.begin("ana");

        attempts.succeeded("ana");

        assertThat(attempts.begin("ana")).isEmpty();
    }

    @Test
    void failuresOlderThanTheLockTimeAreForgotten() {
        fail("ana", LIMIT - 1);
        clock.advance(LOCK);

        fail("ana", LIMIT - 1);

        assertThat(attempts.begin("ana")).isEmpty();
    }

    @Test
    void aFailureJustInsideTheLockTimeStillCounts() {
        fail("ana", LIMIT - 1);
        clock.advance(LOCK.minusSeconds(1));

        attempts.begin("ana");

        assertThat(attempts.begin("ana")).contains(LOCK);
    }

    @Test
    void usernamesAreCountedSeparately() {
        fail("ana", LIMIT);

        assertThat(attempts.begin("bruno")).isEmpty();
    }

    @Test
    void usernamesThatDifferOnlyInCaseShareTheCount() {
        fail("Ana", LIMIT);

        assertThat(attempts.begin("ana")).contains(LOCK);
    }

    @Test
    void aSuccessUnderAnotherCaseResetsTheCount() {
        fail("Ana", LIMIT - 1);

        attempts.succeeded("ANA");

        fail("ana", LIMIT - 1);
        assertThat(attempts.begin("ana")).isEmpty();
    }

    @Test
    void forgetsUsernamesWhoseFailuresAreOlderThanTheLockTime() {
        for (int i = 0; i <= LoginAttempts.PRUNE_ABOVE; i++) {
            attempts.begin("user" + i);
        }
        clock.advance(LOCK);

        attempts.begin("ana");

        assertThat(attempts.trackedUsernames()).isEqualTo(1);
    }

    @Test
    void keepsOldFailuresUntilItTracksMoreThanThePruneLimit() {
        for (int i = 0; i < LoginAttempts.PRUNE_ABOVE; i++) {
            attempts.begin("user" + i);
        }
        clock.advance(LOCK);

        attempts.begin("ana");

        assertThat(attempts.trackedUsernames()).isEqualTo(LoginAttempts.PRUNE_ABOVE + 1);
    }

    @Test
    void keepsLockedUsernamesWhenItForgetsOldFailures() {
        for (int i = 0; i <= LoginAttempts.PRUNE_ABOVE; i++) {
            attempts.begin("user" + i);
        }
        clock.advance(Duration.ofMinutes(1));
        fail("ana", LIMIT);
        clock.advance(LOCK.minusMinutes(1));

        attempts.begin("bruno");

        assertThat(attempts.trackedUsernames()).as("ana and bruno").isEqualTo(2);
        assertThat(attempts.begin("ana")).contains(Duration.ofMinutes(1));
    }

    @Test
    void keepsRecentFailuresWhenItForgetsOldOnes() {
        for (int i = 0; i <= LoginAttempts.PRUNE_ABOVE; i++) {
            attempts.begin("user" + i);
        }

        attempts.begin("ana");

        assertThat(attempts.trackedUsernames()).isEqualTo(LoginAttempts.PRUNE_ABOVE + 2);
    }

    @Test
    void rejectsALimitBelowOne() {
        assertThatIllegalArgumentException().isThrownBy(() -> new LoginAttempts(clock, 0, LOCK));
    }

    @Test
    void acceptsALimitOfOne() {
        LoginAttempts single = new LoginAttempts(clock, 1, LOCK);
        single.begin("ana");

        assertThat(single.begin("ana")).contains(LOCK);
    }

    @Test
    void rejectsALockTimeThatIsNotPositive() {
        assertThatIllegalArgumentException().isThrownBy(() -> new LoginAttempts(clock, LIMIT, Duration.ZERO));
    }

    @Test
    void rejectsANegativeLockTime() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new LoginAttempts(clock, LIMIT, Duration.ofMinutes(-1)));
    }

    private void fail(String username, int times) {
        for (int i = 0; i < times; i++) {
            Optional<Duration> lock = attempts.begin(username);
            assertThat(lock).as("attempt %d of %s", i + 1, username).isEmpty();
        }
    }

    /** A clock the test moves forward by hand. */
    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            throw new UnsupportedOperationException("not needed by the tests");
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
