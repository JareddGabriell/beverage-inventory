package app.beverageinventory.api.http;

import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.persistence.PersistenceException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;

/**
 * A test-only resource that raises each kind of error, so ProblemDetailsIT can
 * check the response the client gets. It lives in src/test, so it is served in
 * the *IT tests only.
 */
@Path("/test/problems")
@PermitAll
public class ProblemProbeResource {

    /** Text that must never reach a response. */
    static final String SECRET_MESSAGE = "internal detail 7f3a: do not show";

    /** A table that has no migration, so PostgreSQL answers with an error that names it. */
    static final String MISSING_TABLE = "problem_probe_missing_table";

    @Inject
    DataSource dataSource;

    public record ProbeBody(@NotBlank String name, @Positive int unitsPerPackage) {
    }

    @POST
    @Path("/validated")
    @Consumes(MediaType.APPLICATION_JSON)
    public void validated(@Valid @NotNull ProbeBody body) {
        // nothing to do: the test is about the validation of the body
    }

    @GET
    @Path("/failure")
    public String failure() {
        throw new IllegalStateException(SECRET_MESSAGE);
    }

    @GET
    @Path("/database-failure")
    public String databaseFailure() throws SQLException {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("SELECT id FROM problem_probe_missing_table");
        }
        return "unreachable";
    }

    @GET
    @Path("/persistence-failure")
    public String persistenceFailure() {
        throw new PersistenceException(SECRET_MESSAGE);
    }

    @GET
    @Path("/invalid-response")
    @Produces(MediaType.APPLICATION_JSON)
    @Valid
    public ProbeBody invalidResponse() {
        return new ProbeBody("", 0);
    }

    @GET
    @Path("/manager-only")
    @RolesAllowed("manager")
    public String managerOnly() {
        return "ok";
    }
}
