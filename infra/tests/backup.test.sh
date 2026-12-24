#!/usr/bin/env bash
# Tests for infra/backup/backup.sh (#70): a pg_dump to the second medium, with
# retention by count, run on a throwaway database. Needs Docker and openssl.
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=../../.githooks/lib/testlib.sh
source "$here/../../.githooks/lib/testlib.sh"
# shellcheck source=lib/throwaway-db.sh
source "$here/lib/throwaway-db.sh"
trap stop_throwaway_db EXIT
start_throwaway_db || exit 1
sql "create table product (id int primary key, name text); insert into product values (1, 'Agua'), (2, 'Suco')" > /dev/null

backup() { in_db bash /opt/backup/backup.sh "$@"; }
# reset_backups: an empty /backups with the marker of the second medium.
reset_backups() { backups_dir 'rm -rf /backups/* /backups/.[!.]* && touch .beverage-inventory-backups'; }
# old_dump <name> <hours ago>: a fake dump, last written that long ago.
old_dump() {
    backups_dir "echo old > $1 && touch -d \"\$(date -d @\$((\$(date +%s) - $2 * 3600)) '+%Y-%m-%d %H:%M:%S')\" $1"
}
has_files() { [[ $(backups_dir "ls -1A | sort | tr '\n' ' '") == "$1" ]]; }
dump_count_is() { [[ $(dump_count) == "$1" ]]; }
# shellcheck disable=SC2016 # expanded by the shell of the container
newest_dump_restores() { in_db sh -c 'pg_restore --list "$(ls -1t /backups/inventory-*.dump | head -n 1)" | grep -q "TABLE public product"'; }

# The second medium: without the marker the directory is not the backup disk
# (an external disk not mounted leaves the empty mount point).
backups_dir 'rm -rf /backups/* /backups/.[!.]*'
expect_fail "refuses a directory without the marker file" backup
expect_pass "writes nothing there" dump_count_is 0
expect_output_contains ".beverage-inventory-backups" "names the missing marker" backup

reset_backups
expect_pass "writes a dump" backup
expect_pass "one dump in the directory" dump_count_is 1
expect_pass "the dump holds the database" newest_dump_restores
expect_pass "leaves no partial file" has_files ".beverage-inventory-backups $(backups_dir 'ls -1 inventory-*.dump') "

# Retention keeps the newest BACKUP_KEEP dumps, the new one included.
reset_backups
old_dump inventory-20261201T040000.dump 72
old_dump inventory-20261202T040000.dump 48
old_dump inventory-20261203T040000.dump 24
old_dump notes.txt 96
BACKUP_KEEP=2 expect_pass "writes a dump with retention" backup
expect_pass "keeps BACKUP_KEEP dumps" dump_count_is 2
expect_pass "keeps the newest old dump" backups_dir 'test -f inventory-20261203T040000.dump'
expect_pass "deletes the older dumps" backups_dir '! test -e inventory-20261201T040000.dump && ! test -e inventory-20261202T040000.dump'
expect_pass "never deletes other files" backups_dir 'test -f notes.txt'

# A failed dump deletes nothing, so a long outage never removes the last good dump.
reset_backups
old_dump inventory-20261201T040000.dump 72
old_dump inventory-20261202T040000.dump 48
BACKUP_KEEP=1 expect_fail "fails when pg_dump fails" in_db env PGDATABASE=missing bash /opt/backup/backup.sh
expect_pass "keeps every old dump after a failure" dump_count_is 2
expect_pass "leaves no partial file after a failure" has_files ".beverage-inventory-backups inventory-20261201T040000.dump inventory-20261202T040000.dump "

for keep in 0 -1 abc ""; do
    BACKUP_KEEP=$keep expect_fail "refuses BACKUP_KEEP='${keep}'" backup
done
expect_pass "writes nothing with an invalid BACKUP_KEEP" dump_count_is 2

# --if-due: the daily run. A dump is due when the newest is 24 hours old.
reset_backups
old_dump inventory-20261223T040000.dump 23
expect_pass "--if-due succeeds when no dump is due" backup --if-due
expect_pass "--if-due writes nothing within 24 hours" dump_count_is 1
reset_backups
old_dump inventory-20261222T040000.dump 25
expect_pass "--if-due writes a dump after 24 hours" backup --if-due
expect_pass "--if-due added one dump" dump_count_is 2
reset_backups
expect_pass "--if-due writes the first dump" backup --if-due
expect_pass "--if-due wrote it" dump_count_is 1

finish
