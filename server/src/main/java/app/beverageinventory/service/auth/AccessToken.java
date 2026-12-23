package app.beverageinventory.service.auth;

import java.time.Duration;

/** A signed access token and how long it is valid. */
public record AccessToken(String value, Duration lifespan) {

    /** Leaves the token out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "AccessToken[lifespan=" + lifespan + "]";
    }
}
