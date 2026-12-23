package app.beverageinventory.api.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A refresh token, for a refresh or a logout. A real one has 43 characters. */
public record RefreshRequest(@NotBlank @Size(max = 100) String refreshToken) {

    /** Leaves the token out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "RefreshRequest[]";
    }
}
