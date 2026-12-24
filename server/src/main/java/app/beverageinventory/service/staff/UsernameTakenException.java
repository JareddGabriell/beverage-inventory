package app.beverageinventory.service.staff;

import java.io.Serial;

/** Another user has the username of a new staff account, whatever its case. */
public class UsernameTakenException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    UsernameTakenException(Throwable cause) {
        super("The username is taken", cause, false, false);
    }
}
