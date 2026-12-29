-- The base of the whole-stock model (#118, decided 2026-12-29): a count is of
-- the whole stock, a product has a package type, and the sign-ups stop asking
-- for a name. This migration only adds and relaxes; it drops no data.

-- How the supplier sells the product: BOX (caixa), BUNDLE (fardo), CRATE
-- (engradado) or UNIT (unidade). The names are the ones of the sync payload
-- and of the app's database (domain.PackageType), so they never change.
ALTER TABLE product ADD COLUMN package_type text;

-- Products from before the types: one unit per package is a single unit, and
-- anything else a box, which the manager can correct in the app.
--
-- The UPDATE fires the change_seq trigger on purpose: the devices pull by
-- change position, so they learn the type only of rows that moved. updated_at
-- stays, because no one edited the product: an edit still queued on a phone
-- must win over this one (last-write-wins).
UPDATE product SET package_type = CASE WHEN units_per_package = 1 THEN 'UNIT' ELSE 'BOX' END;

ALTER TABLE product ALTER COLUMN package_type SET NOT NULL;
ALTER TABLE product ADD CONSTRAINT product_package_type_check
    CHECK (package_type IN ('BOX', 'BUNDLE', 'CRATE', 'UNIT'));
ALTER TABLE product ADD CONSTRAINT product_unit_holds_one_check
    CHECK (package_type <> 'UNIT' OR units_per_package = 1);

-- A count is of the whole stock. The counts of one supplier made before keep
-- it; new ones have none, and nothing reads the column.
ALTER TABLE stock_count ALTER COLUMN supplier_id DROP NOT NULL;

-- The username is what identifies a person in the app. The names already
-- stored stay; accounts created without one come with the sign-ups of #122.
ALTER TABLE app_user ALTER COLUMN name DROP NOT NULL;
ALTER TABLE manager_sign_up ALTER COLUMN name DROP NOT NULL;
