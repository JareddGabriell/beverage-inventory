package app.beverageinventory.api.staff;

import app.beverageinventory.domain.StaffMember;
import java.util.UUID;

/** A staff member in the manager's list (#52). */
public record StaffResponse(UUID id, String username, boolean active) {

    static StaffResponse of(StaffMember member) {
        return new StaffResponse(member.id(), member.username(), member.active());
    }

    /** Leaves the username out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "StaffResponse[id=" + id + ", active=" + active + "]";
    }
}
