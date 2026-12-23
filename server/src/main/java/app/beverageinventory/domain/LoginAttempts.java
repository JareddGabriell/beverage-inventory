package app.beverageinventory.domain;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limits login attempts per username (#47): after {@code maxFailures} failed
 * logins in a row, the username is locked for {@code lockTime}. A success
 * resets the count, and a failure older than the lock time is forgotten.
 *
 * <p>Every attempt counts as a failure as soon as it begins, and
 * {@link #succeeded} takes it back. So parallel requests for one username
 * cannot try more passwords than the limit while the first ones are still
 * being checked.
 *
 * <p>Usernames are compared whatever their case, like the unique index on
 * {@code lower(username)}. Unknown usernames are counted and locked the same
 * way, so a lock does not tell which usernames exist.
 *
 * <p>The state is in memory: a restart forgets it. The map is pruned of
 * expired entries once it holds more than {@value #PRUNE_ABOVE} usernames, so
 * attempts with invented usernames cannot grow it without bound.
 */
public final class LoginAttempts {

    static final int PRUNE_ABOVE = 1_000;

    private final Clock clock;
    private final int maxFailures;
    private final Duration lockTime;
    private final Map<String, State> states = new ConcurrentHashMap<>();

    public LoginAttempts(Clock clock, int maxFailures, Duration lockTime) {
        if (maxFailures < 1) {
            throw new IllegalArgumentException("maxFailures must be at least 1");
        }
        if (lockTime.isNegative() || lockTime.isZero()) {
            throw new IllegalArgumentException("lockTime must be positive");
        }
        this.clock = clock;
        this.maxFailures = maxFailures;
        this.lockTime = lockTime;
    }

    /**
     * Begins a login attempt for the username.
     *
     * @return the time left on the lock when the username is locked, and the
     *         attempt must be refused; empty when the attempt may go on. An
     *         attempt that goes on counts as a failure until
     *         {@link #succeeded} is called.
     */
    public Optional<Duration> begin(String username) {
        Instant now = clock.instant();
        if (states.size() > PRUNE_ABOVE) {
            states.values().removeIf(state -> state.isExpired(now));
        }
        Duration[] refusedFor = new Duration[1];
        states.compute(key(username), (key, previous) -> {
            if (previous != null && previous.isLocked(now, maxFailures)) {
                refusedFor[0] = Duration.between(now, previous.forgetAt());
                return previous;
            }
            int failures = previous == null || previous.isExpired(now) ? 1 : previous.failures() + 1;
            return new State(failures, now.plus(lockTime));
        });
        return Optional.ofNullable(refusedFor[0]);
    }

    /** Takes back the failure counted by {@link #begin}: the login succeeded, and the count starts again. */
    public void succeeded(String username) {
        states.remove(key(username));
    }

    int trackedUsernames() {
        return states.size();
    }

    private static String key(String username) {
        return username.toLowerCase(Locale.ROOT);
    }

    /**
     * The failures in a row of one username, and when they are forgotten: the
     * lock time after the last one. Once they reach the limit, that is also
     * when the lock ends.
     */
    private record State(int failures, Instant forgetAt) {

        boolean isLocked(Instant now, int maxFailures) {
            return failures >= maxFailures && !isExpired(now);
        }

        boolean isExpired(Instant now) {
            return !now.isBefore(forgetAt);
        }
    }
}
