package app.beverageinventory.service.auth;

import java.io.Serial;
import java.time.Duration;

/** A login refused because its username is locked after repeated failures. */
public class LoginLockedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final Duration retryAfter;

    public LoginLockedException(Duration retryAfter) {
        super("Login locked", null, false, false);
        this.retryAfter = retryAfter;
    }

    /** The time left on the lock in whole seconds, rounded up, for a Retry-After header. */
    public long retryAfterSeconds() {
        return Math.ceilDiv(retryAfter.toMillis(), 1000L);
    }
}
