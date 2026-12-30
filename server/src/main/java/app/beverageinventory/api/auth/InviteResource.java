package app.beverageinventory.api.auth;

import app.beverageinventory.service.staff.NewStaff;
import app.beverageinventory.service.staff.StaffInviteService;
import app.beverageinventory.service.staff.StaffSignUpService;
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
    private final StaffSignUpService signUps;

    InviteResource(StaffInviteService service, StaffSignUpService signUps) {
        this.service = service;
        this.signUps = signUps;
    }

    /** Tells whether the code is a new-staff or a reset invite; a wrong code counts as an attempt. */
    @POST
    @Path("/check")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public InviteCheckResponse check(@Valid @NotNull InviteCodeRequest request) {
        return InviteCheckResponse.of(service.check(request.code()));
    }

    /** Sets the new password of a reset invite and returns a session, as a login does. */
    @POST
    @Path("/redeem")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public TokenResponse redeem(@Valid @NotNull RedeemInviteRequest request) {
        return TokenResponse.of(service.redeemReset(request.code(), request.password()));
    }

    /** The first step of a new-staff invite (#137): sends the email code; 204 once it is sent. */
    @POST
    @Path("/sign-up")
    @Consumes(MediaType.APPLICATION_JSON)
    public void startSignUp(@Valid @NotNull StaffSignUpRequest request) {
        signUps.start(new NewStaff(request.id(), request.username(), request.email(), request.password()),
                request.inviteCode());
    }

    /** Creates the staff account, uses the invite up and returns a session, as a login does. */
    @POST
    @Path("/sign-up/confirm")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public TokenResponse confirmSignUp(@Valid @NotNull SignUpConfirmRequest request) {
        return TokenResponse.of(signUps.confirm(request.id(), request.code()));
    }
}
