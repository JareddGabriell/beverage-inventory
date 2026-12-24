package app.beverageinventory.api.auth;

import app.beverageinventory.api.staff.InviteResponse;
import app.beverageinventory.service.staff.CheckedInvite;

/**
 * What an invite code is for (#52): its kind ({@code new-staff} or
 * {@code reset}), the username a reset keeps (null for a new-staff invite),
 * and its expiry as an ISO-8601 instant.
 */
public record InviteCheckResponse(String kind, String username, String expiresAt) {

    static InviteCheckResponse of(CheckedInvite invite) {
        return new InviteCheckResponse(InviteResponse.wireName(invite.kind()), invite.username(),
                invite.expiresAt().toString());
    }

    /** Leaves the username out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "InviteCheckResponse[kind=" + kind + ", expiresAt=" + expiresAt + "]";
    }
}
