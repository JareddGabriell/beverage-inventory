package app.beverageinventory.service.staff;

import java.util.UUID;

/**
 * The account a new-staff invite creates (#52): the id the app generated
 * (offline-sync.md), the name and the username. Any of them may be null in a
 * redeem request; a reset invite ignores them, and a new-staff invite refuses
 * the request without them.
 */
public record NewStaff(UUID id, String name, String username) {

    /** Leaves the personal data out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "NewStaff[id=" + id + "]";
    }
}
