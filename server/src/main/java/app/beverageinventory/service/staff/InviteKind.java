package app.beverageinventory.service.staff;

/** What an invite does when it is redeemed (#52). */
public enum InviteKind {

    /** Creates a staff account with the username and password the redeem gives. */
    NEW_STAFF,

    /** Sets a new password for an existing staff member, whose username stays. */
    RESET
}
