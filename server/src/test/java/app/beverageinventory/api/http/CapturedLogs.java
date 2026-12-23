package app.beverageinventory.api.http;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jboss.logmanager.ExtLogRecord;

/**
 * Collects the log records of the application while a test runs, with the MDC
 * value that the console format prints as the request id. Install it before
 * the request and close it after the test.
 */
public final class CapturedLogs extends Handler implements AutoCloseable {

    /** The MDC key of the request id, as the console log format prints it ({@code %X{requestId}}). */
    public static final String REQUEST_ID_MDC_KEY = "requestId";

    /** One log line: its message, the request id from the MDC, the text of its throwable chain and its level. */
    public record Line(String message, String requestId, String thrownText, String level) {
    }

    private final Logger root = Logger.getLogger("");
    private final List<Line> lines = Collections.synchronizedList(new ArrayList<>());

    private CapturedLogs() {
    }

    public static CapturedLogs install() {
        CapturedLogs logs = new CapturedLogs();
        logs.root.addHandler(logs);
        return logs;
    }

    public List<Line> lines() {
        synchronized (lines) {
            return List.copyOf(lines);
        }
    }

    @Override
    public void publish(LogRecord logRecord) {
        String requestId = logRecord instanceof ExtLogRecord ext ? ext.getMdc(REQUEST_ID_MDC_KEY) : null;
        String message = logRecord instanceof ExtLogRecord ext ? ext.getFormattedMessage() : logRecord.getMessage();
        lines.add(new Line(Objects.toString(message, ""), requestId, thrownText(logRecord.getThrown()),
                logRecord.getLevel().getName()));
    }

    private static String thrownText(Throwable thrown) {
        StringBuilder text = new StringBuilder();
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            text.append(cause).append('\n');
        }
        return text.toString();
    }

    @Override
    public void flush() {
        // nothing buffered
    }

    @Override
    public void close() {
        root.removeHandler(this);
    }
}
