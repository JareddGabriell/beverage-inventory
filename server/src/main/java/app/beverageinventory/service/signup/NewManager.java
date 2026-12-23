package app.beverageinventory.service.signup;

import java.util.UUID;

/** The manager-to-be of a sign-up (#50); the id comes from the app (offline-sync.md). */
public record NewManager(UUID id, String name, String email, String username, String password) {

    /** Leaves the personal data and the password out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "NewManager[id=" + id + "]";
    }
}
