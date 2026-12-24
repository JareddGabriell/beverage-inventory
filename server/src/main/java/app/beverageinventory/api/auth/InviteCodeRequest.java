package app.beverageinventory.api.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The check of an invite code (#52), as the staff member typed it. */
public record InviteCodeRequest(@NotBlank @Size(max = 64) String code) {

    /** Leaves the code out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "InviteCodeRequest[]";
    }
}
