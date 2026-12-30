package app.beverageinventory.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Who may edit a count (#133): its author and the manager. The payload names
 * who made the edit, and the token who sends it, which on a shared phone can
 * be someone else: only the manager may send the edit of another person, so
 * the author of a record is never just a claim of other staff.
 */
public final class CountEditRules {

    private CountEditRules() {
    }

    /** Someone who takes part in an edit. */
    public record Person(UUID id, boolean manager) {
    }

    /**
     * Why the edit is forbidden, or empty.
     *
     * @param author      who made the edit, from the payload
     * @param sender      who sends it, from the token
     * @param countAuthor who made the count
     */
    public static Optional<PushReason> permission(Person author, Person sender, UUID countAuthor) {
        if (!author.manager() && !author.id().equals(countAuthor)) {
            return Optional.of(PushReason.ONLY_AUTHOR_OR_MANAGER_EDITS);
        }
        if (!sender.manager() && !sender.id().equals(author.id())) {
            return Optional.of(PushReason.SENT_BY_SOMEONE_ELSE);
        }
        return Optional.empty();
    }
}
