package app.beverageinventory.api.sync;

import app.beverageinventory.service.sync.SyncPullService;
import app.beverageinventory.service.sync.SyncPushService;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.UriInfo;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

/**
 * Sync between the devices and the server (offline-sync.md). Every signed-in
 * user may push, and the service decides per item what the sender may change;
 * every signed-in user pulls every change.
 */
@Path("/sync")
@RolesAllowed({"manager", "staff"})
public class SyncResource {

    private final SyncPushService pushService;
    private final SyncPullService pullService;
    private final PushItemReader reader;
    private final JsonWebToken token;

    SyncResource(SyncPushService pushService, SyncPullService pullService, PushItemReader reader,
            JsonWebToken token) {
        this.pushService = pushService;
        this.pullService = pullService;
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

    /**
     * The changes after the cursor, one page (#58). The app sends the payload
     * version it reads, and the cursor of its last pull, none on the first.
     *
     * <p>LANDMINE: a new payload version needs a new value in the pattern and
     * its own response shapes, while v2 keeps working: app builds that read v2
     * stay installed on the phones for a while (offline-sync.md). v1 ended
     * with #118, before any build was released.
     */
    @GET
    @Path("/pull")
    @Produces(MediaType.APPLICATION_JSON)
    public SyncPullResponse pull(@QueryParam("version") @NotNull @Pattern(regexp = "v2") String version,
            @Context UriInfo uri) {
        UUID user = UUID.fromString(token.getSubject());
        // Read from the raw query: a @QueryParam turns since= into null, and an
        // empty cursor must be refused, not taken for a first pull.
        String since = uri.getQueryParameters().getFirst("since");
        return SyncPullResponse.of(version, pullService.pull(user, since));
    }
}
