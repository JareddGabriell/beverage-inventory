package app.beverageinventory.api.http;

import app.beverageinventory.api.http.ProblemDetail.InvalidField;
import app.beverageinventory.service.auth.LoginFailedException;
import app.beverageinventory.service.auth.LoginLockedException;
import app.beverageinventory.service.auth.RefreshRefusedException;
import app.beverageinventory.service.passwordreset.PasswordResetRefusedException;
import app.beverageinventory.service.signup.EmailCodeExpiredException;
import app.beverageinventory.service.signup.EmailCodeLockedException;
import app.beverageinventory.service.signup.EmailCodeRefusedException;
import app.beverageinventory.service.signup.InstallCodeRefusedException;
import app.beverageinventory.service.signup.SignUpClosedException;
import app.beverageinventory.service.signup.SignUpLockedException;
import app.beverageinventory.service.staff.AccountTakenException;
import app.beverageinventory.service.staff.InviteEmailsUsedUpException;
import app.beverageinventory.service.staff.InviteRefusedException;
import app.beverageinventory.service.staff.StaffInactiveException;
import app.beverageinventory.service.staff.StaffNotFoundException;
import app.beverageinventory.service.staff.WrongInviteKindException;
import app.beverageinventory.service.sync.InvalidCursorException;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticator;
import io.quarkus.vertx.http.runtime.security.HttpSecurityUtils;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.persistence.PersistenceException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ElementKind;
import jakarta.validation.Path;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.HttpHeaders;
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

    private static final String UNAUTHORIZED_DETAIL = "The request needs a valid access token.";

    private static final String INVALID_FIELDS_DETAIL = "The request has invalid fields.";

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
        return problem(context, Response.Status.BAD_REQUEST, INVALID_FIELDS_DETAIL, errors);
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

    /**
     * A token that is present but expired, badly signed, from another issuer
     * or not a JWT at all.
     */
    @ServerExceptionMapper
    public Uni<Response> authenticationFailed(AuthenticationFailedException exception, RoutingContext context) {
        // Keeps the security event that Quarkus's own mapper would fire.
        HttpSecurityUtils.addAuthenticationFailureToEvent(exception, context);
        return unauthorized(context, UNAUTHORIZED_DETAIL);
    }

    /** No token on an endpoint that needs one. */
    @ServerExceptionMapper
    public Uni<Response> unauthorized(UnauthorizedException exception, RoutingContext context) {
        return unauthorized(context, UNAUTHORIZED_DETAIL);
    }

    /**
     * An unknown username, a wrong password or an inactive account: one
     * response for the three, so the client cannot tell which usernames exist.
     */
    @ServerExceptionMapper
    public Uni<Response> loginFailed(LoginFailedException exception, RoutingContext context) {
        return unauthorized(context, "The username or password is incorrect, or the account is inactive.");
    }

    /** Any refused refresh: the client must sign in again, whatever the reason. */
    @ServerExceptionMapper
    public Uni<Response> refreshRefused(RefreshRefusedException exception, RoutingContext context) {
        return unauthorized(context, "The refresh token is not valid. Sign in again.");
    }

    @ServerExceptionMapper
    public Response loginLocked(LoginLockedException exception, RoutingContext context) {
        return problemBuilder(context, Response.Status.TOO_MANY_REQUESTS,
                "Too many failed logins for this username. Try again after the time in Retry-After.", null)
                .header(HttpHeaders.RETRY_AFTER, exception.retryAfterSeconds())
                .build();
    }

    /** The manager exists: neither sign-up endpoint will ever succeed again. */
    @ServerExceptionMapper
    public Response signUpClosed(SignUpClosedException exception, RoutingContext context) {
        return problem(context, Response.Status.CONFLICT, "The sign-up is closed: the manager already exists.", null);
    }

    @ServerExceptionMapper
    public Response installCodeRefused(InstallCodeRefusedException exception, RoutingContext context) {
        return problem(context, Response.Status.FORBIDDEN, "The install code is not valid.", null);
    }

    @ServerExceptionMapper
    public Response signUpLocked(SignUpLockedException exception, RoutingContext context) {
        return problemBuilder(context, Response.Status.TOO_MANY_REQUESTS,
                "Too many wrong install codes. Try again after the time in Retry-After.", null)
                .header(HttpHeaders.RETRY_AFTER, exception.retryAfterSeconds())
                .build();
    }

    @ServerExceptionMapper
    public Response emailCodeRefused(EmailCodeRefusedException exception, RoutingContext context) {
        return problem(context, Response.Status.BAD_REQUEST, "The email code is not correct.", null);
    }

    @ServerExceptionMapper
    public Response emailCodeExpired(EmailCodeExpiredException exception, RoutingContext context) {
        return problem(context, Response.Status.GONE,
                "The email code expired, or a newer start replaced the sign-up. Start the sign-up again.", null);
    }

    /** No Retry-After: waiting does not help, only a new start does. */
    @ServerExceptionMapper
    public Response emailCodeLocked(EmailCodeLockedException exception, RoutingContext context) {
        return problem(context, Response.Status.TOO_MANY_REQUESTS,
                "Too many wrong email codes. Start the sign-up again.", null);
    }

    /**
     * Every refused password reset confirmation: one response, so the client
     * cannot tell which addresses have an account (decided on #51, 2026-12-23).
     */
    @ServerExceptionMapper
    public Response passwordResetRefused(PasswordResetRefusedException exception, RoutingContext context) {
        return problem(context, Response.Status.BAD_REQUEST,
                "The email or the code is not valid, or the code expired or was used. Request a new code.", null);
    }

    /**
     * Every refused invite code: one response, so the client cannot tell
     * which part of the code was wrong (decided on #52, 2026-12-24).
     */
    @ServerExceptionMapper
    public Response inviteRefused(InviteRefusedException exception, RoutingContext context) {
        return problem(context, Response.Status.BAD_REQUEST,
                "The invite code is not valid, or it expired or was used. Ask the manager for a new invite.", null);
    }

    /** The app checks the code first, which tells the kind; an app from before #137 redeems a new-staff invite. */
    @ServerExceptionMapper
    public Response wrongInviteKind(WrongInviteKindException exception, RoutingContext context) {
        return problem(context, Response.Status.BAD_REQUEST,
                "This endpoint does not take an invite of this kind. A new-staff invite needs a sign-up with an email,"
                        + " and a reset invite a new password.", null);
    }

    /** No Retry-After: waiting does not help, only another invite does. */
    @ServerExceptionMapper
    public Response inviteEmailsUsedUp(InviteEmailsUsedUpException exception, RoutingContext context) {
        return problem(context, Response.Status.TOO_MANY_REQUESTS,
                "The invite sent too many emails. Ask the manager for a new invite.", null);
    }

    /** One conflict for the username and one for the email: the app tells them apart by the field in errors. */
    @ServerExceptionMapper
    public Response accountTaken(AccountTakenException exception, RoutingContext context) {
        return exception.isEmail()
                ? problem(context, Response.Status.CONFLICT, "Another account has the email. Use another one.",
                        List.of(new InvalidField("email", "is taken")))
                : problem(context, Response.Status.CONFLICT, "The username is taken. Choose another one.",
                        List.of(new InvalidField("username", "is taken")));
    }

    @ServerExceptionMapper
    public Response staffNotFound(StaffNotFoundException exception, RoutingContext context) {
        return problem(context, Response.Status.NOT_FOUND, "No staff member has this id.", null);
    }

    @ServerExceptionMapper
    public Response staffInactive(StaffInactiveException exception, RoutingContext context) {
        return problem(context, Response.Status.CONFLICT,
                "The staff member is inactive, so the account cannot get a reset invite.", null);
    }

    /**
     * A pull cursor the server did not issue (#58). The app recovers by
     * pulling again from the start, without a cursor.
     */
    @ServerExceptionMapper
    public Response invalidCursor(InvalidCursorException exception, RoutingContext context) {
        return problem(context, Response.Status.BAD_REQUEST,
                "The cursor is not one this server issued. Pull again without a cursor.", null);
    }

    /** A valid token without the role the endpoint needs. */
    @ServerExceptionMapper
    public Response forbidden(ForbiddenException exception, RoutingContext context) {
        return problem(context, Response.Status.FORBIDDEN, "The access token does not allow this operation.", null);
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

    /**
     * A 401 with the challenge of the authentication mechanism, so the
     * WWW-Authenticate header that Quarkus's own mapper sends is kept.
     */
    private static Uni<Response> unauthorized(RoutingContext context, String detail) {
        HttpAuthenticator authenticator = context.get(HttpAuthenticator.class.getName());
        if (authenticator == null) {
            return Uni.createFrom().item(problem(context, Response.Status.UNAUTHORIZED, detail, null));
        }
        return authenticator.getChallenge(context)
                .map(challenge -> withChallenge(context, challenge, detail))
                .onFailure().recoverWithItem(() -> problem(context, Response.Status.UNAUTHORIZED, detail, null));
    }

    private static Response withChallenge(RoutingContext context, ChallengeData challenge, String detail) {
        if (challenge == null) {
            return problem(context, Response.Status.UNAUTHORIZED, detail, null);
        }
        Response.StatusType status = Response.Status.fromStatusCode(challenge.status);
        Response.ResponseBuilder response = problemBuilder(context,
                status == null ? Response.Status.UNAUTHORIZED : status, detail, null);
        challenge.getHeaders().forEach((name, value) -> response.header(name.toString(), value));
        return response.build();
    }

    private static Response problem(RoutingContext context, Response.StatusType status, String detail,
            List<InvalidField> errors) {
        return problemBuilder(context, status, detail, errors).build();
    }

    private static Response.ResponseBuilder problemBuilder(RoutingContext context, Response.StatusType status,
            String detail, List<InvalidField> errors) {
        var body = new ProblemDetail(ProblemDetail.ABOUT_BLANK, status.getReasonPhrase(), status.getStatusCode(),
                detail, context.request().path(), RequestIds.of(context), errors);
        return Response.status(status.getStatusCode())
                .type(ProblemDetail.MEDIA_TYPE)
                .entity(body);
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
