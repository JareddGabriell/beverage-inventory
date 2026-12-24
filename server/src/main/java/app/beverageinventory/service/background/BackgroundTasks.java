package app.beverageinventory.service.background;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import java.sql.SQLException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.jboss.logging.Logger;
import org.jboss.logging.MDC;

/**
 * Runs work after the response, on one thread, in the order it was handed
 * over (#51). The password reset start uses it so that its response time does
 * not depend on whether the address is the manager's.
 *
 * <p>A task keeps the request id of the request that handed it over, so its
 * log lines match the request. A failure is logged here, once, and goes
 * nowhere else: the client already has its response.
 *
 * <p>LANDMINE: one thread, so tasks run in order. The *IT tests rely on it to
 * prove that a start sent nothing (api.auth.PasswordResetRequests). A pool
 * would make those tests pass or fail by chance.
 */
@ApplicationScoped
public class BackgroundTasks {

    private static final Logger LOG = Logger.getLogger(BackgroundTasks.class);

    /** The MDC key of api.http.RequestIds, which this layer cannot depend on. */
    private static final String REQUEST_ID_MDC_KEY = "requestId";

    private static final long STOP_WAIT_SECONDS = 10;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(Thread.ofPlatform().name("background-tasks").daemon(true).factory());

    /** Hands the task over and returns at once. {@code name} identifies it in the log, and must hold no personal data. */
    public void run(String name, Runnable task) {
        Object requestId = MDC.get(REQUEST_ID_MDC_KEY);
        executor.execute(() -> {
            if (requestId != null) {
                MDC.put(REQUEST_ID_MDC_KEY, requestId);
            }
            try {
                task.run();
            } catch (RuntimeException failure) {
                logFailure(name, failure);
            } finally {
                MDC.remove(REQUEST_ID_MDC_KEY);
            }
        });
    }

    @PreDestroy
    void stop() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(STOP_WAIT_SECONDS, TimeUnit.SECONDS)) {
                LOG.warn("Background tasks still running at shutdown were abandoned");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * observability.md: the message of a database exception can carry the SQL
     * and its bound values, so neither it nor the stack trace is logged.
     */
    private static void logFailure(String name, RuntimeException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql) {
                LOG.errorf("Background task failed: %s, database error %s, SQL state %s", name,
                        failure.getClass().getName(), sql.getSQLState());
                return;
            }
        }
        LOG.errorf(failure, "Background task failed: %s", name);
    }
}
