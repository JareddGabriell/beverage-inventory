package app.beverageinventory.api.auth;

import app.beverageinventory.service.staff.NewStaff;
import app.beverageinventory.service.staff.StaffInviteService;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * The staff side of an invite (#52), "Tenho um convite" in the app. Open to
 * everyone: the code the manager shared is the credential. Refusals are
 * problem details (api.http.ProblemDetailsMapper).
 */
@Path("/auth/invite")
@PermitAll
public class InviteResource {

    private final StaffInviteService service;

    InviteResource(StaffInviteService service) {
        this.service = service;
    }

    /** Tells whether the code is a new-staff or a reset invite; a wrong code counts as an attempt. */
    @POST
    @Path("/check")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public InviteCheckResponse check(@Valid @NotNull InviteCodeRequest request) {
        return InviteCheckResponse.of(service.check(request.code()));
    }

    /** Creates the staff account, or sets the new password, and returns a session, as a login does. */
    @POST
    @Path("/redeem")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public TokenResponse redeem(@Valid @NotNull RedeemInviteRequest request) {
        return TokenResponse.of(service.redeem(request.code(),
                new NewStaff(request.id(), request.name(), request.username()), request.password()));
    }
}
