package app.beverageinventory.repository;

import java.util.UUID;

/** The pending password reset of a manager (#51), after an attempt was counted on it. */
public record PendingReset(UUID userId, String name, String codeHash) {

    /** Leaves the name and the hash out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "PendingReset[userId=" + userId + "]";
    }
}
