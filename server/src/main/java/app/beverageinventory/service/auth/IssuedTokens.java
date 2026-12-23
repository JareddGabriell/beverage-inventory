package app.beverageinventory.service.auth;

import java.time.Duration;

/**
 * The tokens a login or a refresh hands out, an access token and the next
 * refresh token, and the user they belong to.
 */
public record IssuedTokens(AccessToken access, String refreshToken, Duration refreshLifetime, SignedInUser user) {

    /** Leaves the tokens out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "IssuedTokens[access=" + access + ", refreshLifetime=" + refreshLifetime + ", user=" + user + "]";
    }
}
