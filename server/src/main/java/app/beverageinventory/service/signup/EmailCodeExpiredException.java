package app.beverageinventory.service.signup;

import java.io.Serial;

/** No pending sign-up has this id any more: its code expired, or a newer start replaced it. */
public class EmailCodeExpiredException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public EmailCodeExpiredException() {
        super("The sign-up expired or was replaced", null, false, false);
    }
}
