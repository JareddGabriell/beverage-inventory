package app.beverageinventory.domain;

import java.time.Instant;

/** Last-write-wins on the device's updated_at, for catalog edits (#57, offline-sync.md). */
public final class LastWriteWins {

    /** What to do with an incoming version of an entity. */
    public enum Decision {
        /** Store it: the entity is new, or the incoming version is newer. */
        APPLY,
        /** Nothing to do: the stored version has the same updated_at. */
        DUPLICATE,
        /** Ignore it: the stored version is newer. */
        STALE
    }

    private LastWriteWins() {
    }

    /**
     * @param stored   the updated_at of the stored version, or null when the entity is new
     * @param incoming the updated_at of the incoming version
     */
    public static Decision decide(Instant stored, Instant incoming) {
        if (stored == null || incoming.isAfter(stored)) {
            return Decision.APPLY;
        }
        return incoming.equals(stored) ? Decision.DUPLICATE : Decision.STALE;
    }
}
