package app.beverageinventory.service.staff;

import java.io.Serial;

/** The staff member is inactive, so it cannot get a reset invite. */
public class StaffInactiveException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    StaffInactiveException() {
        super("The staff member is inactive", null, false, false);
    }
}
