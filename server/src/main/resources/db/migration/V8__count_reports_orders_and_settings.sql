-- A count becomes a report (#133, decided 2026-12-30): it has a start and an
-- end, it can be corrected through edit records, and the orders made from it
-- are kept. The header of the order message becomes a setting. This migration
-- only adds; no row of an existing table is written, so no count is pulled again.

-- When the count began; counted_at is when it ended. The counts made before
-- have no start.
ALTER TABLE stock_count ADD COLUMN started_at timestamptz;
ALTER TABLE stock_count ADD CONSTRAINT stock_count_start_check CHECK (started_at <= counted_at);

-- A correction of a finished count: one product, from the units its author saw
-- to the new ones. Append-only, like the count, which never changes
-- (offline-sync.md). The current units of a product are those of its newest
-- edit by edited_at, then by id.
--
-- old_quantity is what the author's phone showed, which may not be the value
-- of now: two phones can edit offline, and both edits are kept. It is null
-- when the edit adds a product that the count did not have.
CREATE TABLE stock_count_edit (
    id             uuid        PRIMARY KEY,
    stock_count_id uuid        NOT NULL,
    product_id     uuid        NOT NULL,
    author_id      uuid        NOT NULL,
    sender_id      uuid        NOT NULL,
    old_quantity   integer,
    new_quantity   integer     NOT NULL,
    edited_at      timestamptz NOT NULL,
    received_at    timestamptz NOT NULL DEFAULT now(),
    change_seq     bigint      NOT NULL,
    change_xid     xid8        NOT NULL,
    CONSTRAINT stock_count_edit_count_fk FOREIGN KEY (stock_count_id) REFERENCES stock_count (id),
    CONSTRAINT stock_count_edit_product_fk FOREIGN KEY (product_id) REFERENCES product (id),
    CONSTRAINT stock_count_edit_author_fk FOREIGN KEY (author_id) REFERENCES app_user (id),
    CONSTRAINT stock_count_edit_sender_fk FOREIGN KEY (sender_id) REFERENCES app_user (id),
    CONSTRAINT stock_count_edit_old_quantity_check CHECK (old_quantity >= 0),
    CONSTRAINT stock_count_edit_new_quantity_check CHECK (new_quantity >= 0)
);

-- The order of one supplier, made from a count and opened in WhatsApp.
-- Append-only: an order that changed is another order. "order" is a reserved
-- word, so the table is not named after the ORDER of the sync payload.
CREATE TABLE supplier_order (
    id             uuid        PRIMARY KEY,
    stock_count_id uuid        NOT NULL,
    supplier_id    uuid        NOT NULL,
    author_id      uuid        NOT NULL,
    sender_id      uuid        NOT NULL,
    ordered_at     timestamptz NOT NULL,
    -- The whole text as it left for WhatsApp. Free text: never log it.
    message        text        NOT NULL,
    received_at    timestamptz NOT NULL DEFAULT now(),
    change_seq     bigint      NOT NULL,
    change_xid     xid8        NOT NULL,
    CONSTRAINT supplier_order_count_fk FOREIGN KEY (stock_count_id) REFERENCES stock_count (id),
    CONSTRAINT supplier_order_supplier_fk FOREIGN KEY (supplier_id) REFERENCES supplier (id),
    CONSTRAINT supplier_order_author_fk FOREIGN KEY (author_id) REFERENCES app_user (id),
    CONSTRAINT supplier_order_sender_fk FOREIGN KEY (sender_id) REFERENCES app_user (id)
);

-- What was ordered. The package is the one of that moment, because the
-- product can change later. A line has no id and no place of its own in the
-- change order: it is written, and pulled, with its order.
CREATE TABLE supplier_order_item (
    supplier_order_id uuid    NOT NULL,
    product_id        uuid    NOT NULL,
    packages          integer NOT NULL,
    package_type      text    NOT NULL,
    units_per_package integer NOT NULL,
    CONSTRAINT supplier_order_item_pkey PRIMARY KEY (supplier_order_id, product_id),
    CONSTRAINT supplier_order_item_order_fk FOREIGN KEY (supplier_order_id) REFERENCES supplier_order (id),
    CONSTRAINT supplier_order_item_product_fk FOREIGN KEY (product_id) REFERENCES product (id),
    CONSTRAINT supplier_order_item_packages_check CHECK (packages >= 1),
    CONSTRAINT supplier_order_item_units_per_package_check CHECK (units_per_package >= 1),
    CONSTRAINT supplier_order_item_package_type_check CHECK (package_type IN ('BOX', 'BUNDLE', 'CRATE', 'UNIT')),
    CONSTRAINT supplier_order_item_unit_holds_one_check CHECK (package_type <> 'UNIT' OR units_per_package = 1)
);

-- The settings of the restaurant, last-write-wins by updated_at like the
-- catalog. Empty until the manager saves one; the app has the defaults.
--
-- LANDMINE: one record with a fixed id, the constant of
-- domain.RestaurantSettings and of the app. With an id made on each phone,
-- two phones of the manager would leave two records.
CREATE TABLE restaurant_settings (
    id           uuid        PRIMARY KEY,
    order_header text        NOT NULL,
    updated_at   timestamptz NOT NULL,
    change_seq   bigint      NOT NULL,
    change_xid   xid8        NOT NULL,
    CONSTRAINT restaurant_settings_single_check CHECK (id = '3f0d5d1c-6c1e-4b7a-9a52-7a1f0c9e2b64')
);

CREATE TRIGGER stock_count_edit_change_seq BEFORE INSERT OR UPDATE ON stock_count_edit
    FOR EACH ROW EXECUTE FUNCTION set_change_seq();
CREATE TRIGGER supplier_order_change_seq BEFORE INSERT OR UPDATE ON supplier_order
    FOR EACH ROW EXECUTE FUNCTION set_change_seq();
CREATE TRIGGER restaurant_settings_change_seq BEFORE INSERT OR UPDATE ON restaurant_settings
    FOR EACH ROW EXECUTE FUNCTION set_change_seq();

CREATE INDEX stock_count_edit_change_idx ON stock_count_edit (change_xid, change_seq);
CREATE INDEX supplier_order_change_idx ON supplier_order (change_xid, change_seq);
