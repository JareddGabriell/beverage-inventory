package app.beverageinventory.api.auth;

import app.beverageinventory.service.auth.AccessToken;
import app.beverageinventory.service.auth.LoginService;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * Sign-in with a username and a password. Open to everyone: it is how a
 * client gets its first token. A failed or locked login is a problem details
 * response (api.http.ProblemDetailsMapper).
 */
@Path("/auth/login")
@PermitAll
public class LoginResource {

    private final LoginService loginService;

    LoginResource(LoginService loginService) {
        this.loginService = loginService;
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public AccessTokenResponse login(@Valid @NotNull LoginRequest request) {
        AccessToken token = loginService.login(request.username(), request.password());
        return new AccessTokenResponse(token.value(), "Bearer", token.lifespan().toSeconds());
    }
}
