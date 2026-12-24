package app.beverageinventory.repository;

import java.io.Serial;

/**
 * A line of a pushed count has the id of a line of another count. Thrown out
 * of the transaction, so the count and its other lines are rolled back.
 */
public class LineIdInUseException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    LineIdInUseException() {
        super("A line id of the count belongs to another count", null, false, false);
    }
}
