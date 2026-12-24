package app.beverageinventory.api.sync;

import app.beverageinventory.service.sync.SyncPushService;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

/**
 * Sync between the devices and the server (offline-sync.md). Every signed-in
 * user may push; the service decides per item what the sender may change.
 */
@Path("/sync")
@RolesAllowed({"manager", "staff"})
public class SyncResource {

    private final SyncPushService pushService;
    private final PushItemReader reader;
    private final JsonWebToken token;

    SyncResource(SyncPushService pushService, PushItemReader reader, JsonWebToken token) {
        this.pushService = pushService;
        this.reader = reader;
        this.token = token;
    }

    /** Applies a batch of the device's changes and answers with one result per item (#57). */
    @POST
    @Path("/push")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public SyncPushResponse push(@Valid @NotNull SyncPushRequest request) {
        UUID sender = UUID.fromString(token.getSubject());
        boolean manager = token.getGroups().contains("manager");
        return SyncPushResponse.of(request.version(), pushService.push(sender, manager, reader.read(request.items())));
    }
}
