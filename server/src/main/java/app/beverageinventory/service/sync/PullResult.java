package app.beverageinventory.service.sync;

import app.beverageinventory.domain.PulledChange;
import java.util.List;

/**
 * A page of GET /sync/pull (#58).
 *
 * @param changes the changes in change order, at most one page
 * @param cursor  the opaque cursor to send with the next pull: after the last
 *                change, or the one received when the page is empty
 * @param hasMore whether more changes wait after this page
 */
public record PullResult(List<PulledChange> changes, String cursor, boolean hasMore) {

    public PullResult {
        changes = List.copyOf(changes);
    }
}
