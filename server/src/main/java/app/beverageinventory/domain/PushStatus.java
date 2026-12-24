package app.beverageinventory.domain;

/** The result of one item of POST /sync/push (#57); the client gets the name in lower case. */
public enum PushStatus {
    APPLIED,
    DUPLICATE,
    STALE,
    FORBIDDEN,
    INVALID
}
