package app.beverageinventory.domain;

/**
 * Why POST /sync/push did not apply an item (#57). The constant name is the
 * {@code reason} the client gets: a stable code that the app turns into its
 * own text on the queue screen. Never rename a constant; old app builds stay
 * installed on the phones (offline-sync.md). Never reuse the name of one that
 * was removed either: the app keeps its text for the entries that were
 * refused with it (STOCK_PAIR_INCOMPLETE, MIN_STOCK_NEGATIVE and
 * MIN_STOCK_ABOVE_TARGET, until #123).
 */
public enum PushReason {
    /** duplicate: the same version of the item was already applied. */
    ALREADY_APPLIED,
    /** stale: the server holds a newer version of the item. */
    OLDER_THAN_STORED,
    /** forbidden: only the manager edits suppliers and products. */
    STAFF_CANNOT_EDIT_CATALOG,
    /** forbidden: only the manager changes the settings (#133). */
    STAFF_CANNOT_CHANGE_SETTINGS,
    /** forbidden: only the manager orders (#133). */
    STAFF_CANNOT_ORDER,
    /** forbidden: an edit made by someone who is neither the author of the count nor the manager (#133). */
    ONLY_AUTHOR_OR_MANAGER_EDITS,
    /** forbidden: an edit sent by someone who neither made it nor is the manager (#133). */
    SENT_BY_SOMEONE_ELSE,
    /** invalid: an unknown type, or a payload without a required field or with an unreadable id or time. */
    MALFORMED_ITEM,
    UPDATED_AT_IN_FUTURE,
    DELETED_AT_IN_FUTURE,
    COUNTED_AT_IN_FUTURE,
    EDITED_AT_IN_FUTURE,
    ORDERED_AT_IN_FUTURE,
    /** A count whose start is after its end. */
    STARTED_AFTER_END,
    NAME_REQUIRED,
    /** An order without its message, or settings without the header of the message. */
    TEXT_REQUIRED,
    TEXT_TOO_LONG,
    UNITS_PER_PACKAGE_BELOW_ONE,
    /** A line of an order without a package. */
    PACKAGES_BELOW_ONE,
    /** A product sold by the unit with more than one unit per package. */
    UNIT_HOLDS_ONE,
    UNKNOWN_SUPPLIER,
    /** A product that is not deleted, under a deleted supplier. */
    SUPPLIER_DELETED,
    NO_ITEMS,
    QUANTITY_NEGATIVE,
    /** Two lines of one count, or of one order, for the same product. */
    PRODUCT_REPEATED,
    UNKNOWN_AUTHOR,
    UNKNOWN_PRODUCT,
    /** An edit or an order of a count that the server does not have. */
    UNKNOWN_COUNT,
    /** A count line whose id belongs to a line of another count. */
    ITEM_ID_IN_USE
}
