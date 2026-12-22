package app.beverageinventory.architecture;

import io.quarkus.security.Authenticated;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;

/**
 * Test-only resources for the access rule in ArchitectureTest. They have no
 * class-level {@code @Path} on purpose, so Quarkus does not serve them in the
 * *IT tests: the rule looks only at the HTTP method annotations.
 */
interface AccessRuleFixtures {

    class Unprotected {

        @GET
        public String list() {
            return "";
        }
    }

    class ProtectedMethods {

        @GET
        @PermitAll
        public String list() {
            return "";
        }

        @POST
        @RolesAllowed("manager")
        public String create() {
            return "";
        }
    }

    @Authenticated
    class ProtectedClass {

        @GET
        public String list() {
            return "";
        }
    }
}
