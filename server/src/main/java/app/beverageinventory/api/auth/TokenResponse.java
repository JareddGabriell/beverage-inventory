package app.beverageinventory.api.auth;

import app.beverageinventory.service.auth.IssuedTokens;

/**
 * The answer to a login or a refresh: the access token to send as
 * {@code Authorization: Bearer <accessToken>}, valid for {@code expiresIn}
 * seconds, and the refresh token for the next refresh, valid for
 * {@code refreshExpiresIn} seconds.
 */
public record TokenResponse(String accessToken, String tokenType, long expiresIn, String refreshToken,
        long refreshExpiresIn) {

    static TokenResponse of(IssuedTokens tokens) {
        return new TokenResponse(tokens.access().value(), "Bearer", tokens.access().lifespan().toSeconds(),
                tokens.refreshToken(), tokens.refreshLifetime().toSeconds());
    }

    /** Leaves the tokens out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "TokenResponse[tokenType=" + tokenType + ", expiresIn=" + expiresIn
                + ", refreshExpiresIn=" + refreshExpiresIn + "]";
    }
}
