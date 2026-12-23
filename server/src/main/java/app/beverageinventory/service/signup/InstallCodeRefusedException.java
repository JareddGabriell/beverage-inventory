package app.beverageinventory.service.signup;

import java.io.Serial;

/** The install code of a sign-up start is not the server's. */
public class InstallCodeRefusedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    InstallCodeRefusedException() {
        super("The install code is not valid", null, false, false);
    }
}
