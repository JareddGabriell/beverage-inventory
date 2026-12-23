package app.beverageinventory.api.auth;

/**
 * The answer to a successful login: the access token to send as
 * {@code Authorization: Bearer <accessToken>}, valid for {@code expiresIn} seconds.
 */
public record AccessTokenResponse(String accessToken, String tokenType, long expiresIn) {

    /** Leaves the token out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "AccessTokenResponse[tokenType=" + tokenType + ", expiresIn=" + expiresIn + "]";
    }
}
