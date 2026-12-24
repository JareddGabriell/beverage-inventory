package app.beverageinventory.service.staff;

import java.io.Serial;

/** No staff member has the id: it is unknown, or it is the manager. */
public class StaffNotFoundException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    StaffNotFoundException() {
        super("No staff member has this id", null, false, false);
    }
}
