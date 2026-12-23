package app.beverageinventory.service.signup;

import java.io.Serial;

/** The manager exists, so the sign-up is closed for good. */
public class SignUpClosedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    SignUpClosedException() {
        super("The sign-up is closed: the manager exists", null, false, false);
    }
}
