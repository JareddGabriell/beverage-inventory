package app.beverageinventory.api.sync;

import tools.jackson.databind.JsonNode;

/**
 * One item of a push: its type (SUPPLIER, PRODUCT or COUNT) and the payload
 * the app stored in its outbox, kept as a JSON tree until PushItemReader
 * reads it on its own.
 */
public record PushItemRequest(String type, JsonNode payload) {

    /** Leaves the payload out: it can hold personal data (security.md). */
    @Override
    public String toString() {
        return "PushItemRequest[type=" + type + "]";
    }
}
