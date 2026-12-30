package app.beverageinventory.service.staff;

import java.util.UUID;

/** The staff member-to-be of a new-staff invite (#137); the id comes from the app (offline-sync.md). */
public record NewStaff(UUID id, String username, String email, String password) {

    /** Leaves the personal data and the password out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "NewStaff[id=" + id + "]";
    }
}
