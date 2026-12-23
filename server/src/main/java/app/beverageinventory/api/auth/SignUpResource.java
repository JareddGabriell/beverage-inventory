package app.beverageinventory.api.auth;

import app.beverageinventory.service.signup.ManagerSignUpService;
import app.beverageinventory.service.signup.NewManager;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * The one-time manager sign-up (#50). Open to everyone: the install code and
 * the email code are the credentials. Refusals are problem details
 * (api.http.ProblemDetailsMapper).
 */
@Path("/auth/sign-up")
@PermitAll
public class SignUpResource {

    private final ManagerSignUpService service;

    SignUpResource(ManagerSignUpService service) {
        this.service = service;
    }

    /** Sends the email code; 204 once it is sent. */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public void start(@Valid @NotNull SignUpStartRequest request) {
        service.start(new NewManager(request.id(), request.name(), request.email(), request.username(),
                request.password()), request.installCode());
    }

    /** Creates the manager and returns its session, as a login does. */
    @POST
    @Path("/confirm")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public TokenResponse confirm(@Valid @NotNull SignUpConfirmRequest request) {
        return TokenResponse.of(service.confirm(request.id(), request.code()));
    }
}
