package app.beverageinventory.api.http;

import io.quarkus.security.Authenticated;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import org.eclipse.microprofile.jwt.JsonWebToken;

/**
 * A test-only protected resource (#47), so AccessTokenIT can check what a
 * client gets with a missing, expired, invalid or wrong-role token. It lives
 * in src/test, so it is served in the *IT tests only.
 */
@Path("/test/access")
public class AccessProbeResource {

    @Inject
    JsonWebToken token;

    /** Answers with the subject of the token, so a test can see whose token was accepted. */
    @GET
    @Path("/manager-only")
    @RolesAllowed("manager")
    public String managerOnly() {
        return token.getSubject();
    }

    @GET
    @Path("/signed-in")
    @Authenticated
    public String signedIn() {
        return token.getSubject();
    }
}
