package app.beverageinventory.api.auth;

import app.beverageinventory.service.auth.LoginService;
import app.beverageinventory.service.auth.SessionService;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * Sign-in, refresh and sign-out. Open to everyone: a client calls them when
 * it has no valid access token. The refresh token in the body is the
 * credential of a refresh and a logout. Refusals are problem details
 * (api.http.ProblemDetailsMapper).
 */
@Path("/auth")
@PermitAll
public class AuthResource {

    private final LoginService loginService;
    private final SessionService sessionService;

    AuthResource(LoginService loginService, SessionService sessionService) {
        this.loginService = loginService;
        this.sessionService = sessionService;
    }

    @POST
    @Path("/login")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public TokenResponse login(@Valid @NotNull LoginRequest request) {
        return TokenResponse.of(loginService.login(request.username(), request.password()));
    }

    @POST
    @Path("/refresh")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public TokenResponse refresh(@Valid @NotNull RefreshRequest request) {
        return TokenResponse.of(sessionService.refresh(request.refreshToken()));
    }

    /** Answers 204 whether or not the token was known, so a retry after a lost response also succeeds. */
    @POST
    @Path("/logout")
    @Consumes(MediaType.APPLICATION_JSON)
    public void logout(@Valid @NotNull RefreshRequest request) {
        sessionService.logout(request.refreshToken());
    }
}
