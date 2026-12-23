package app.beverageinventory.service.auth;

import app.beverageinventory.domain.LoginAttempts;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import java.time.Clock;
import java.time.Duration;

/**
 * The login attempt limit decided on #47 (2026-12-23): 5 failed logins in a
 * row lock a username for 15 minutes.
 */
public class LoginLimits {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK_TIME = Duration.ofMinutes(15);

    /** The application clock. The *IT tests replace it with one they can move forward. */
    @Produces
    @Singleton
    Clock clock() {
        return Clock.systemUTC();
    }

    @Produces
    @Singleton
    LoginAttempts loginAttempts(Clock clock) {
        return new LoginAttempts(clock, MAX_FAILURES, LOCK_TIME);
    }
}
