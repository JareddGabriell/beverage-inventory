package app.beverageinventory.service.sync;

import app.beverageinventory.domain.PushReason;
import app.beverageinventory.domain.PushStatus;

/** The result of one pushed item, with the type and id the client sent; reason is null when it applied. */
public record PushResult(String type, String id, PushStatus status, PushReason reason) {

    static PushResult applied(String type, String id) {
        return new PushResult(type, id, PushStatus.APPLIED, null);
    }
}
