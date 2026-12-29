package app.beverageinventory.service.staff;

import app.beverageinventory.domain.StaffMember;
import app.beverageinventory.repository.StaffRepository;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.jboss.logging.Logger;

/** The manager's view of the staff (#52): the list and the deactivation. Log lines name users by id only. */
@ApplicationScoped
public class StaffService {

    private static final Logger LOG = Logger.getLogger(StaffService.class);

    private final StaffRepository repository;
    private final Clock clock;

    StaffService(StaffRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** Every staff member, active or not, by username. */
    public List<StaffMember> list() {
        return repository.list();
    }

    /**
     * Deactivates the staff member, revokes every refresh token family of the
     * member and deletes its pending invite. Deactivating again changes nothing.
     *
     * @throws StaffNotFoundException when no staff member has the id
     */
    public void deactivate(UUID id) {
        if (!repository.deactivate(id, clock.instant())) {
            LOG.infof("Deactivation refused for user %s: not a staff member", id);
            throw new StaffNotFoundException();
        }
        LOG.infof("Staff member %s deactivated: every refresh token family revoked", id);
    }
}
