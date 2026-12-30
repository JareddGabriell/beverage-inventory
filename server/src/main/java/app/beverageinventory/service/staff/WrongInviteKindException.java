package app.beverageinventory.service.staff;

import java.io.Serial;

/**
 * A valid invite code of the other kind: a new-staff invite is redeemed by a
 * sign-up with a confirmed email (#137), and a reset invite by a new password.
 */
public class WrongInviteKindException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    WrongInviteKindException() {
        super("The invite is of the other kind", null, false, false);
    }
}
