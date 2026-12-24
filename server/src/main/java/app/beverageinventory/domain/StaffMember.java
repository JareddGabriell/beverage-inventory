package app.beverageinventory.domain;

import java.util.UUID;

/** A staff member as the manager's list shows it (#52): public id, name, username and whether the account is active. */
public record StaffMember(UUID id, String name, String username, boolean active) {

    /** Leaves the name and the username out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "StaffMember[id=" + id + ", active=" + active + "]";
    }
}
