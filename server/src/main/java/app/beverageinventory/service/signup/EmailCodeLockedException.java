package app.beverageinventory.service.signup;

import java.io.Serial;

/** The email code took too many wrong attempts and no longer works. */
public class EmailCodeLockedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public EmailCodeLockedException() {
        super("Too many wrong email codes", null, false, false);
    }
}
