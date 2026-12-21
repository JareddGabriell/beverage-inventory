package app.beverageinventory.api.http;

import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.util.UUID;
import org.jboss.logging.MDC;

/**
 * Gives every HTTP request a request id (observability.md): a random UUID,
 * returned in the X-Request-Id response header, put in the problem details of
 * an error, and in the MDC under {@value #MDC_KEY}, which the console log
 * format prints on every log line of the request.
 *
 * <p>It is a Vert.x filter, not a JAX-RS filter, so it also covers the
 * responses outside the REST layer, such as /q/health.
 *
 * <p>The server always generates the id and ignores an X-Request-Id sent by
 * the client, so a client cannot write arbitrary text into the log lines.
 */
@ApplicationScoped
public class RequestIds {

    public static final String HEADER = "X-Request-Id";
    static final String MDC_KEY = "requestId";

    private static final String CONTEXT_KEY = RequestIds.class.getName();

    // Vert.x filters with a higher priority run first; this one runs before
    // anything that could log or fail.
    private static final int PRIORITY = 10_000;

    void register(@Observes Filters filters) {
        filters.register(RequestIds::assign, PRIORITY);
    }

    static String of(RoutingContext context) {
        return context.get(CONTEXT_KEY);
    }

    private static void assign(RoutingContext context) {
        String requestId = UUID.randomUUID().toString();
        context.put(CONTEXT_KEY, requestId);
        // LANDMINE: Quarkus keeps the MDC in the Vert.x duplicated context of
        // the request, so this value follows the request to the worker thread
        // of the resource and does not leak into other requests.
        MDC.put(MDC_KEY, requestId);
        context.response().putHeader(HEADER, requestId);
        context.next();
    }
}
