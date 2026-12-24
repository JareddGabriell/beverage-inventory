package app.beverageinventory.service.staff;

import java.io.Serial;
import java.util.List;

/**
 * A new-staff invite was redeemed without the id, the name or the username
 * of the account. The request is checked against the kind of the invite, which
 * only the code tells, so Bean Validation cannot catch it.
 */
public class InviteFieldsMissingException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    // Never serialized: the exception only travels to the problem mapper.
    private final transient List<String> fields;

    InviteFieldsMissingException(List<String> fields) {
        super("A new-staff invite needs more fields", null, false, false);
        this.fields = List.copyOf(fields);
    }

    /** The names of the missing fields in the request body. */
    public List<String> fields() {
        return fields;
    }
}
