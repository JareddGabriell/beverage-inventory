package app.beverageinventory.api.staff;

import app.beverageinventory.service.staff.StaffInviteService;
import app.beverageinventory.service.staff.StaffService;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import java.util.UUID;
import org.jboss.resteasy.reactive.ResponseStatus;

/**
 * Staff management (#52), for the manager only: the server refuses a staff
 * token with a 403 whatever the app shows (server-architecture.md).
 */
@Path("/staff")
@RolesAllowed("manager")
public class StaffResource {

    private final StaffService staff;
    private final StaffInviteService invites;

    StaffResource(StaffService staff, StaffInviteService invites) {
        this.staff = staff;
        this.invites = invites;
    }

    /** Every staff member, active or not, by username. */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public List<StaffResponse> list() {
        return staff.list().stream().map(StaffResponse::of).toList();
    }

    /** A new-staff invite, or a reset invite for a staff member; the code is returned this once. */
    @POST
    @Path("/invites")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    public InviteResponse createInvite(@Valid @NotNull CreateInviteRequest request) {
        return InviteResponse.of(invites.create(request.staffId()));
    }

    /** Deactivates the staff member and ends every session of the member; 204, also when already inactive. */
    @POST
    @Path("/{id}/deactivate")
    public void deactivate(@PathParam("id") UUID id) {
        staff.deactivate(id);
    }
}
