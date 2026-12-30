package app.beverageinventory.api.http;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * An error response in the RFC 9457 format (which replaces RFC 7807 and keeps
 * its members), sent as application/problem+json. {@code requestId} and
 * {@code errors} are extension members: the request id of the X-Request-Id
 * header, and the invalid fields of a 400 caused by Bean Validation or the
 * taken field of a 409.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProblemDetail(
        String type,
        String title,
        int status,
        String detail,
        String instance,
        String requestId,
        List<InvalidField> errors) {

    public static final String MEDIA_TYPE = "application/problem+json";

    public ProblemDetail {
        errors = errors == null ? null : List.copyOf(errors);
    }

    /**
     * RFC 9457 type for a problem that has no more meaning than its HTTP
     * status; the title is then the reason phrase of the status.
     */
    static final String ABOUT_BLANK = "about:blank";

    /** One field that failed Bean Validation or is taken, named by its path in the request body. */
    public record InvalidField(String field, String message) {
    }
}
