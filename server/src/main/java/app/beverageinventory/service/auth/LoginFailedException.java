package app.beverageinventory.service.auth;

import java.io.Serial;

/**
 * A login with an unknown username, a wrong password or an inactive account.
 * The three are one exception on purpose: the client must not learn which.
 */
public class LoginFailedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public LoginFailedException() {
        super("Login failed", null, false, false);
    }
}
