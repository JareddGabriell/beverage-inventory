package app.beverageinventory.service.sync;

import app.beverageinventory.domain.PullCursor;
import app.beverageinventory.domain.PulledChange;
import app.beverageinventory.repository.SyncPullRepository;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * GET /sync/pull (#58, offline-sync.md): the changes after the device's
 * cursor, one page at a time. Every signed-in user gets every change: staff
 * need the catalog and the counts to count and to order.
 */
@ApplicationScoped
public class SyncPullService {

    private static final Logger LOG = Logger.getLogger(SyncPullService.class);

    private final SyncPullRepository changes;
    private final int pageSize;

    SyncPullService(SyncPullRepository changes, @ConfigProperty(name = "sync.pull.page-size") int pageSize) {
        this.changes = changes;
        this.pageSize = pageSize;
    }

    /**
     * The page after the cursor.
     *
     * @param userId the user of the access token, for the log
     * @param since  the cursor of the last pull, or null for a device that never pulled
     * @throws InvalidCursorException when the cursor is not one this server issued
     */
    public PullResult pull(UUID userId, String since) {
        PullCursor after = since == null ? PullCursor.START
                : PullCursor.decode(since).orElseThrow(InvalidCursorException::new);
        List<PulledChange> read = changes.changesAfter(after, pageSize + 1);
        boolean hasMore = read.size() > pageSize;
        List<PulledChange> page = hasMore ? read.subList(0, pageSize) : read;
        PullCursor next = page.isEmpty() ? after : page.getLast().position();
        LOG.infof("Sync pull by user %s: %d changes, more pages: %b", userId, page.size(), hasMore);
        return new PullResult(page, next.encode(), hasMore);
    }
}
