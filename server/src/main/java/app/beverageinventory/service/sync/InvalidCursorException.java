package app.beverageinventory.service.sync;

import java.io.Serial;

/** The cursor of a pull is not one this server issued (#58). */
public class InvalidCursorException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    InvalidCursorException() {
        super("The pull cursor is not one the server issued", null, false, false);
    }
}
