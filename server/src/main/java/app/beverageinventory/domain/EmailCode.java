package app.beverageinventory.domain;

import java.time.Duration;
import java.util.Locale;
import java.util.random.RandomGenerator;

/**
 * The code sent by email: 6 digits, valid for 15 minutes, and invalidated by
 * the 5th wrong attempt. The same rules for the manager's sign-up (decided on
 * #50, 2026-12-23), the password reset (#51) and the staff sign-up (#137).
 */
public final class EmailCode {

    public static final Duration VALIDITY = Duration.ofMinutes(15);

    public static final int MAX_ATTEMPTS = 5;

    private static final int CODES = 1_000_000;

    private EmailCode() {
    }

    /** A new code, leading zeros included, drawn from the generator: pass a {@link java.security.SecureRandom}. */
    public static String generate(RandomGenerator random) {
        return String.format(Locale.ROOT, "%06d", random.nextInt(CODES));
    }
}
