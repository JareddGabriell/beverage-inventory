package app.beverageinventory.service.staff;

import java.time.Instant;

/** A new invite: its code, returned this once, its kind and when it expires. */
public record CreatedInvite(String code, InviteKind kind, Instant expiresAt) {

    /** Leaves the code out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "CreatedInvite[kind=" + kind + ", expiresAt=" + expiresAt + "]";
    }
}
