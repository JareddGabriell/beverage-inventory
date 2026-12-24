package app.beverageinventory.api.staff;

import app.beverageinventory.service.staff.CreatedInvite;
import app.beverageinventory.service.staff.InviteKind;

/**
 * A new invite (#52): the code, shown this once, its kind ({@code new-staff}
 * or {@code reset}) and its expiry as an ISO-8601 instant.
 */
public record InviteResponse(String code, String kind, String expiresAt) {

    static InviteResponse of(CreatedInvite invite) {
        return new InviteResponse(invite.code(), wireName(invite.kind()), invite.expiresAt().toString());
    }

    /** The kind as the app reads it, in the check response too. */
    public static String wireName(InviteKind kind) {
        return switch (kind) {
            case NEW_STAFF -> "new-staff";
            case RESET -> "reset";
        };
    }

    /** Leaves the code out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "InviteResponse[kind=" + kind + ", expiresAt=" + expiresAt + "]";
    }
}
