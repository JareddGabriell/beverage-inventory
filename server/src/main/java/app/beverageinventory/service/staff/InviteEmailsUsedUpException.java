package app.beverageinventory.service.staff;

import java.io.Serial;

/** The invite has sent all the emails it may: only another invite helps. */
public class InviteEmailsUsedUpException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    InviteEmailsUsedUpException() {
        super("The invite sent too many emails", null, false, false);
    }
}
