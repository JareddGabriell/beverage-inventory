package app.beverageinventory.api.staff;

import app.beverageinventory.domain.StaffMember;
import java.util.UUID;

/** A staff member in the manager's list (#52). */
public record StaffResponse(UUID id, String name, String username, boolean active) {

    static StaffResponse of(StaffMember member) {
        return new StaffResponse(member.id(), member.name(), member.username(), member.active());
    }

    /** Leaves the name and the username out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "StaffResponse[id=" + id + ", active=" + active + "]";
    }
}
