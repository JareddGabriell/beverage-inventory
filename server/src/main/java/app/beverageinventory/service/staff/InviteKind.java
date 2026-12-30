package app.beverageinventory.service.staff;

/** What an invite does when it is redeemed (#52). */
public enum InviteKind {

    /** Creates a staff account, once its email is confirmed (#137). */
    NEW_STAFF,

    /** Sets a new password for an existing staff member, whose username stays. */
    RESET
}
