package app.beverageinventory.api.auth;

import app.beverageinventory.service.passwordreset.PasswordResetService;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * The password reset by email (#51), for the manager and the staff (#137).
 * Open to everyone: the code sent to the email is the credential. Refusals are problem details
 * (api.http.ProblemDetailsMapper).
 */
@Path("/auth/password-reset")
@PermitAll
public class PasswordResetResource {

    private final PasswordResetService service;

    PasswordResetResource(PasswordResetService service) {
        this.service = service;
    }

    /** 204 for every address: the response does not tell whether an account has it. */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public void start(@Valid @NotNull PasswordResetStartRequest request) {
        service.start(request.email());
    }

    /** Sets the new password and returns a new session, as a login does. */
    @POST
    @Path("/confirm")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public TokenResponse confirm(@Valid @NotNull PasswordResetConfirmRequest request) {
        return TokenResponse.of(service.confirm(request.email(), request.code(), request.newPassword()));
    }
}
