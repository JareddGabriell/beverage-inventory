-- GET /sync/pull (#58) resolves the LANDMINE in V1: change_seq is taken when
-- a row is written, not when its transaction commits, so a cursor on
-- change_seq alone skips a change that commits after a higher number was
-- pulled.
--
-- Every change now also records the transaction that wrote it
-- (pg_current_xact_id(), the 64-bit top-level id, which never wraps around).
-- The pull orders changes by (change_xid, change_seq) and returns only the
-- changes of transactions older than every transaction still in progress,
-- pg_snapshot_xmin(pg_current_snapshot()). Every transaction below that
-- horizon has finished, so no change can later appear behind a cursor the
-- server handed out.
--
-- LANDMINE: a transaction that stays open holds back every change written
-- after it started, in every table, until it ends. Keep write transactions
-- short; a long one delays the pull of every device, it does not lose data.
--
-- Rows written before this migration are committed: they get 0, which sorts
-- them first, in change_seq order. Adding the column with a constant default
-- does not rewrite the rows nor fire the change_seq trigger.

ALTER TABLE app_user ADD COLUMN change_xid xid8 NOT NULL DEFAULT '0';
ALTER TABLE app_user ALTER COLUMN change_xid DROP DEFAULT;
ALTER TABLE supplier ADD COLUMN change_xid xid8 NOT NULL DEFAULT '0';
ALTER TABLE supplier ALTER COLUMN change_xid DROP DEFAULT;
ALTER TABLE product ADD COLUMN change_xid xid8 NOT NULL DEFAULT '0';
ALTER TABLE product ALTER COLUMN change_xid DROP DEFAULT;
ALTER TABLE stock_count ADD COLUMN change_xid xid8 NOT NULL DEFAULT '0';
ALTER TABLE stock_count ALTER COLUMN change_xid DROP DEFAULT;
-- The items of a count are pulled with their count, which their transaction
-- also wrote; the column is here because the trigger sets it on every synced table.
ALTER TABLE stock_count_item ADD COLUMN change_xid xid8 NOT NULL DEFAULT '0';
ALTER TABLE stock_count_item ALTER COLUMN change_xid DROP DEFAULT;

-- The same trigger function as in V1, which every synced table already uses,
-- now sets both columns, whatever the client sent.
CREATE OR REPLACE FUNCTION set_change_seq() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    NEW.change_seq := nextval('change_seq');
    NEW.change_xid := pg_current_xact_id();
    RETURN NEW;
END;
$$;

-- Pull reads each table in (change_xid, change_seq) order from a cursor; the
-- change_seq indexes of V1 no longer serve it.
CREATE INDEX app_user_change_idx ON app_user (change_xid, change_seq);
CREATE INDEX supplier_change_idx ON supplier (change_xid, change_seq);
CREATE INDEX product_change_idx ON product (change_xid, change_seq);
CREATE INDEX stock_count_change_idx ON stock_count (change_xid, change_seq);
DROP INDEX app_user_change_seq_idx;
DROP INDEX supplier_change_seq_idx;
DROP INDEX product_change_seq_idx;
DROP INDEX stock_count_change_seq_idx;
DROP INDEX stock_count_item_change_seq_idx;
