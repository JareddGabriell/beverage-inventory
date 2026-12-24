package app.beverageinventory.service.staff;

import java.time.Instant;

/** What a valid invite code is: its kind, the username it keeps for a reset invite (null otherwise), and its expiry. */
public record CheckedInvite(InviteKind kind, String username, Instant expiresAt) {

    /** Leaves the username out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "CheckedInvite[kind=" + kind + ", expiresAt=" + expiresAt + "]";
    }
}
