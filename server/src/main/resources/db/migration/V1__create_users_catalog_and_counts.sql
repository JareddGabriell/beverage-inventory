-- The tables of the MVP data model (docs/decisions-and-roadmap.md, Data model).
-- Ids are UUIDs generated on the client before the first write
-- (offline-sync.md): no id column has a default.
-- Constraints are named, so a violation names the rule it broke.

-- Every synced table has a change_seq from this one sequence, set by the
-- trigger below on every insert and update, whatever the client sent. Pull
-- pages are ordered by it (offline-sync.md), and the pull cursor is built on it.
--
-- LANDMINE: change_seq is taken when a row is written, not when its
-- transaction commits. A transaction that takes 41 and commits after another
-- one that took 42 makes a pull that already returned 42 skip 41 forever. The
-- pull endpoint must not hand out a cursor past a change that is still in
-- flight, or devices lose rows. One way: record the writing transaction
-- (pg_current_xact_id()) with each change and return only the rows of
-- transactions older than pg_snapshot_xmin(pg_current_snapshot()).
CREATE SEQUENCE change_seq AS bigint;

CREATE FUNCTION set_change_seq() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    NEW.change_seq := nextval('change_seq');
    RETURN NEW;
END;
$$;

CREATE TABLE app_user (
    id            uuid        PRIMARY KEY,
    username      text        NOT NULL,
    email         text,
    name          text        NOT NULL,
    role          text        NOT NULL,
    active        boolean     NOT NULL,
    password_hash text        NOT NULL,
    created_at    timestamptz NOT NULL,
    updated_at    timestamptz NOT NULL,
    change_seq    bigint      NOT NULL,
    CONSTRAINT app_user_role_check CHECK (role IN ('manager', 'staff'))
);

-- Usernames and emails are unique whatever their case: "Ana" and "ana" are
-- the same login, and so are two spellings of one email address. Users
-- without an email do not collide: a unique index ignores nulls.
CREATE UNIQUE INDEX app_user_username_key ON app_user (lower(username));
CREATE UNIQUE INDEX app_user_email_key ON app_user (lower(email));

-- Exactly one manager (decisions-and-roadmap.md, Accounts), enforced by the
-- database and not only by the sign-up code. A deactivated manager still counts.
CREATE UNIQUE INDEX app_user_one_manager ON app_user (role) WHERE role = 'manager';

CREATE TABLE supplier (
    id         uuid        PRIMARY KEY,
    name       text        NOT NULL,
    whatsapp   text,
    notes      text,
    updated_at timestamptz NOT NULL,
    deleted_at timestamptz,
    change_seq bigint      NOT NULL
);

CREATE TABLE product (
    id                uuid        PRIMARY KEY,
    supplier_id       uuid        NOT NULL,
    name              text        NOT NULL,
    description       text,
    units_per_package integer     NOT NULL,
    min_stock         integer,
    target_stock      integer,
    updated_at        timestamptz NOT NULL,
    deleted_at        timestamptz,
    change_seq        bigint      NOT NULL,
    CONSTRAINT product_supplier_fk FOREIGN KEY (supplier_id) REFERENCES supplier (id),
    CONSTRAINT product_units_per_package_check CHECK (units_per_package >= 1),
    -- Minimum and target are optional but set together, with min <= target.
    CONSTRAINT product_stock_pair_check CHECK ((min_stock IS NULL) = (target_stock IS NULL)),
    CONSTRAINT product_min_stock_check CHECK (min_stock >= 0),
    CONSTRAINT product_min_le_target_check CHECK (min_stock <= target_stock)
);

CREATE INDEX product_supplier_idx ON product (supplier_id);

-- Counts are append-only (offline-sync.md): a correction is a new count.
-- Named stock_count, not count, so the table does not read as the SQL
-- aggregate count() in queries.
CREATE TABLE stock_count (
    id          uuid        PRIMARY KEY,
    supplier_id uuid        NOT NULL,
    author_id   uuid        NOT NULL,
    sender_id   uuid        NOT NULL,
    counted_at  timestamptz NOT NULL,
    received_at timestamptz NOT NULL DEFAULT now(),
    change_seq  bigint      NOT NULL,
    CONSTRAINT stock_count_supplier_fk FOREIGN KEY (supplier_id) REFERENCES supplier (id),
    CONSTRAINT stock_count_author_fk FOREIGN KEY (author_id) REFERENCES app_user (id),
    CONSTRAINT stock_count_sender_fk FOREIGN KEY (sender_id) REFERENCES app_user (id)
);

CREATE INDEX stock_count_supplier_idx ON stock_count (supplier_id);

CREATE TABLE stock_count_item (
    id             uuid    PRIMARY KEY,
    stock_count_id uuid    NOT NULL,
    product_id     uuid    NOT NULL,
    quantity       integer NOT NULL,
    note           text,
    change_seq     bigint  NOT NULL,
    CONSTRAINT stock_count_item_count_fk FOREIGN KEY (stock_count_id) REFERENCES stock_count (id),
    CONSTRAINT stock_count_item_product_fk FOREIGN KEY (product_id) REFERENCES product (id),
    CONSTRAINT stock_count_item_quantity_check CHECK (quantity >= 0),
    -- One line per product in a count: a second quantity for the same
    -- product would make the count ambiguous.
    CONSTRAINT stock_count_item_count_product_key UNIQUE (stock_count_id, product_id)
);

-- stock_count_id is the first column of stock_count_item_count_product_key,
-- whose index also serves lookups by count.
CREATE INDEX stock_count_item_product_idx ON stock_count_item (product_id);

CREATE TRIGGER app_user_change_seq BEFORE INSERT OR UPDATE ON app_user
    FOR EACH ROW EXECUTE FUNCTION set_change_seq();
CREATE TRIGGER supplier_change_seq BEFORE INSERT OR UPDATE ON supplier
    FOR EACH ROW EXECUTE FUNCTION set_change_seq();
CREATE TRIGGER product_change_seq BEFORE INSERT OR UPDATE ON product
    FOR EACH ROW EXECUTE FUNCTION set_change_seq();
CREATE TRIGGER stock_count_change_seq BEFORE INSERT OR UPDATE ON stock_count
    FOR EACH ROW EXECUTE FUNCTION set_change_seq();
CREATE TRIGGER stock_count_item_change_seq BEFORE INSERT OR UPDATE ON stock_count_item
    FOR EACH ROW EXECUTE FUNCTION set_change_seq();

-- Pull reads each table in change_seq order, from a cursor.
CREATE INDEX app_user_change_seq_idx ON app_user (change_seq);
CREATE INDEX supplier_change_seq_idx ON supplier (change_seq);
CREATE INDEX product_change_seq_idx ON product (change_seq);
CREATE INDEX stock_count_change_seq_idx ON stock_count (change_seq);
CREATE INDEX stock_count_item_change_seq_idx ON stock_count_item (change_seq);
