package app.beverageinventory.api.auth;

import app.beverageinventory.service.auth.IssuedTokens;

/**
 * The answer to a login, a refresh or a sign-up confirmation: the access
 * token to send as {@code Authorization: Bearer <accessToken>}, valid for
 * {@code expiresIn} seconds, the refresh token for the next refresh, valid
 * for {@code refreshExpiresIn} seconds, and the user they belong to.
 */
public record TokenResponse(String accessToken, String tokenType, long expiresIn, String refreshToken,
        long refreshExpiresIn, UserResponse user) {

    static TokenResponse of(IssuedTokens tokens) {
        return new TokenResponse(tokens.access().value(), "Bearer", tokens.access().lifespan().toSeconds(),
                tokens.refreshToken(), tokens.refreshLifetime().toSeconds(), UserResponse.of(tokens.user()));
    }

    /** Leaves the tokens out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "TokenResponse[tokenType=" + tokenType + ", expiresIn=" + expiresIn
                + ", refreshExpiresIn=" + refreshExpiresIn + ", user=" + user + "]";
    }
}
