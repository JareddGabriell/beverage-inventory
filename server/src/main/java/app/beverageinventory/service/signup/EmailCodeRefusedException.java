package app.beverageinventory.service.signup;

import java.io.Serial;

/** The email code of a sign-up confirmation is wrong. */
public class EmailCodeRefusedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public EmailCodeRefusedException() {
        super("The email code is not correct", null, false, false);
    }
}
