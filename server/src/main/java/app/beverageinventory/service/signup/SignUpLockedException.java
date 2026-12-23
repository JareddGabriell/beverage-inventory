package app.beverageinventory.service.signup;

import java.io.Serial;
import java.time.Duration;

/** Too many wrong install codes in a row: the sign-up start is locked for a while. */
public class SignUpLockedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final Duration retryAfter;

    SignUpLockedException(Duration retryAfter) {
        super("The sign-up start is locked after repeated wrong install codes", null, false, false);
        this.retryAfter = retryAfter;
    }

    /** The time left on the lock, rounded up to whole seconds, for the Retry-After header. */
    public long retryAfterSeconds() {
        return Math.ceilDiv(retryAfter.toMillis(), 1000L);
    }
}
