package app.beverageinventory.service.auth;

import java.util.UUID;

/** The user a session belongs to, as the app shows it and keeps it offline (#53). */
public record SignedInUser(UUID id, String username, String role) {

    /** Leaves the username out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "SignedInUser[id=" + id + ", role=" + role + "]";
    }
}
