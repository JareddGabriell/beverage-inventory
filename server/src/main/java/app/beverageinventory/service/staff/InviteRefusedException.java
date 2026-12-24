package app.beverageinventory.service.staff;

import java.io.Serial;

/** A refused invite code, whatever the reason: not a code, unknown, wrong, expired,
 * used, replaced, or with no attempt left. One exception, so one response for all of them. */
public class InviteRefusedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    InviteRefusedException() {
        super("The invite code was refused", null, false, false);
    }
}
