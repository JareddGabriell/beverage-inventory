package app.beverageinventory.service.passwordreset;

import java.io.Serial;

/**
 * A refused password reset confirmation, whatever the reason: an address that
 * is not the active manager's, a wrong, expired, used or replaced code, or a
 * code with no attempt left. One exception, so one response for all of them.
 */
public class PasswordResetRefusedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    PasswordResetRefusedException() {
        super("The password reset was refused", null, false, false);
    }
}
