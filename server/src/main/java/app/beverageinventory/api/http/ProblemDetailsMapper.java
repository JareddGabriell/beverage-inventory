package app.beverageinventory.api.http;

import app.beverageinventory.api.http.ProblemDetail.InvalidField;
import io.vertx.ext.web.RoutingContext;
import jakarta.persistence.PersistenceException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ElementKind;
import jakarta.validation.Path;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;
import tools.jackson.databind.exc.MismatchedInputException;

/**
 * The one place where exceptions become HTTP errors (server-architecture.md):
 * every error leaves as RFC 9457 problem details with the request id, and no
 * exception text, stack trace or database message reaches the response.
 *
 * <p>Each method handles the most specific exception type Quarkus would
 * otherwise map with its own, non-problem, response; {@link #unexpected}
 * catches the rest as a 500.
 */
public class ProblemDetailsMapper {

    private static final Logger LOG = Logger.getLogger(ProblemDetailsMapper.class);

    @ServerExceptionMapper
    public Response invalidFields(ConstraintViolationException exception, RoutingContext context) {
        if (exception.getConstraintViolations().stream().anyMatch(violation -> isReturnValue(violation.getPropertyPath()))) {
            // A response that fails its own constraints is a bug in the server,
            // not in the request.
            return unexpected(exception, context);
        }
        List<InvalidField> errors = exception.getConstraintViolations().stream()
                .map(violation -> new InvalidField(fieldOf(violation.getPropertyPath()), violation.getMessage()))
                .sorted(Comparator.comparing(InvalidField::field))
                .toList();
        return problem(context, Response.Status.BAD_REQUEST, "The request has invalid fields.", errors);
    }

    @ServerExceptionMapper
    public Response unreadableBody(MismatchedInputException exception, RoutingContext context) {
        return problem(context, Response.Status.BAD_REQUEST, "The request body does not match the expected JSON.", null);
    }

    @ServerExceptionMapper
    public Response notFound(NotFoundException exception, RoutingContext context) {
        return problem(context, Response.Status.NOT_FOUND, "No resource exists at this path.", null);
    }

    @ServerExceptionMapper
    public Response httpError(WebApplicationException exception, RoutingContext context) {
        Response.StatusType status = exception.getResponse().getStatusInfo();
        return problem(context, status, "The request could not be processed.", null);
    }

    @ServerExceptionMapper
    public Response unexpected(Throwable exception, RoutingContext context) {
        if (isDatabaseError(exception)) {
            // observability.md: the message of a database exception can carry the
            // SQL and its bound values, so neither it nor the stack trace is logged.
            LOG.errorf("Unexpected database error %s, SQL state %s",
                    exception.getClass().getName(), sqlStateOf(exception));
        } else {
            LOG.errorf(exception, "Unexpected error %s", exception.getClass().getName());
        }
        return problem(context, Response.Status.INTERNAL_SERVER_ERROR,
                "An unexpected error occurred. Quote the request id when reporting it.", null);
    }

    private static Response problem(RoutingContext context, Response.StatusType status, String detail,
            List<InvalidField> errors) {
        var body = new ProblemDetail(ProblemDetail.ABOUT_BLANK, status.getReasonPhrase(), status.getStatusCode(),
                detail, context.request().path(), RequestIds.of(context), errors);
        return Response.status(status.getStatusCode())
                .type(ProblemDetail.MEDIA_TYPE)
                .entity(body)
                .build();
    }

    /**
     * The path of the field in the request body, such as {@code name}, without
     * the method and parameter; the parameter name when the constraint is on
     * the parameter itself, such as a missing body.
     */
    private static String fieldOf(Path path) {
        StringBuilder field = new StringBuilder();
        String parameter = "";
        for (Path.Node node : path) {
            if (node.getKind() == ElementKind.PARAMETER) {
                parameter = node.getName();
            } else if (node.getKind() == ElementKind.PROPERTY) {
                if (!field.isEmpty()) {
                    field.append('.');
                }
                field.append(node.getName());
            }
        }
        return field.isEmpty() ? parameter : field.toString();
    }

    private static boolean isReturnValue(Path path) {
        for (Path.Node node : path) {
            if (node.getKind() == ElementKind.RETURN_VALUE) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDatabaseError(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException || cause instanceof PersistenceException) {
                return true;
            }
        }
        return false;
    }

    private static String sqlStateOf(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return "unknown";
    }
}
