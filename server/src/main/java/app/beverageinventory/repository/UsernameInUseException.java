package app.beverageinventory.repository;

import java.io.Serial;

/**
 * Another user has the username, whatever its case. Thrown inside the
 * transaction of a redeem, so the invite it deleted comes back.
 */
public class UsernameInUseException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    UsernameInUseException() {
        super("The username is in use", null, false, false);
    }
}
