package app.beverageinventory.repository;

import java.util.UUID;

/** The active manager found by email, for a password reset (#51). */
public record ManagerContact(UUID id, String email) {

    /** Leaves the email out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "ManagerContact[id=" + id + "]";
    }
}
