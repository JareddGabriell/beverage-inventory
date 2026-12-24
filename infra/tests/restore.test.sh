#!/usr/bin/env bash
# Tests for infra/backup/restore.sh (#70), on a throwaway database: a dump of
# backup.sh brings the database back, and a failed restore leaves the current
# database as it was. Needs Docker and openssl.
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=../../.githooks/lib/testlib.sh
source "$here/../../.githooks/lib/testlib.sh"
# shellcheck source=lib/throwaway-db.sh
source "$here/lib/throwaway-db.sh"
trap 'close_session; stop_throwaway_db' EXIT
start_throwaway_db || exit 1

restore() { in_db bash /opt/backup/restore.sh "$@"; }
databases() { in_db psql -qtA -d postgres -c "select string_agg(datname, ' ' order by datname) from pg_database where datname like 'inventory%'"; }
product_names() { sql "select string_agg(name, ',' order by id) from product"; }
is() { [[ $("${@:2}") == "$1" ]]; }

# The state at backup time, then changes made after it.
sql "create table product (id int primary key, name text); insert into product values (1, 'Agua'), (2, 'Suco')" > /dev/null
backups_dir 'touch .beverage-inventory-backups'
in_db bash /opt/backup/backup.sh > /dev/null 2>&1
dump="/backups/$(backups_dir 'ls -1 inventory-*.dump | head -n 1')"
sql "delete from product where id = 2; create table later (id int)" > /dev/null

# Failures first: each one leaves the current database untouched.
expect_fail "fails on a missing file" restore /backups/missing.dump
backups_dir 'echo "not a dump" > broken.dump'
expect_fail "fails on a file that is not a dump" restore /backups/broken.dump
expect_status 2 "usage error without a file" restore
open_session 120 || exit 1
expect_fail "fails while another session uses the database" restore "$dump"
expect_output_contains "Stop the server" "tells to stop the server first" restore "$dump"
close_session
expect_pass "the failures kept the current data" is "Agua" product_names
expect_pass "the failures left no other database" is "inventory" databases

# The restore itself.
expect_pass "restores the dump" restore "$dump"
expect_pass "brings back the rows of the dump" is "Agua,Suco" product_names
expect_pass "drops what came after the dump" is "0" sql "select count(*) from pg_tables where tablename = 'later'"
before=$(databases | tr ' ' '\n' | grep '^inventory_before_restore_')
expect_pass "keeps the replaced database under another name" test -n "$before"
expect_pass "the kept database holds the replaced data" is "1" \
    in_db psql -qtA -d "${before:-none}" -c "select count(*) from pg_tables where tablename = 'later'"
expect_output_contains "inventory_before_restore_" "names the kept database" restore "$dump"

finish
