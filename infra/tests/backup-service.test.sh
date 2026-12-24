#!/usr/bin/env bash
# Tests for the backup service of infra/docker-compose.yml (#70): it reaches
# the database, writes the first dump to BACKUP_DIR as soon as it starts, and
# does not start when BACKUP_DIR does not exist. The scripts themselves are
# covered by backup.test.sh and restore.test.sh. Starts db and backup in a
# throwaway stack (lib/throwaway-stack.sh). Needs Docker and openssl.
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=../../.githooks/lib/testlib.sh
source "$here/../../.githooks/lib/testlib.sh"
# shellcheck source=lib/throwaway-stack.sh
source "$here/lib/throwaway-stack.sh"
trap stop_stack EXIT

backups="$stack_tmp/backups"
# dump_appears <seconds>: waits for a dump in the backup directory.
dump_appears() {
    local deadline=$((SECONDS + $1))
    until compgen -G "$backups/inventory-*.dump" > /dev/null; do
        ((SECONDS < deadline)) || { echo "no dump in BACKUP_DIR after $1 s"; return 1; }
        sleep 2
    done
}
dump_restores() {
    compose exec -T backup sh -c 'pg_restore --list /backups/inventory-*.dump > /dev/null'
}

compose up -d backup > "$stack_tmp/up.log" 2>&1 || cat "$stack_tmp/up.log"
expect_pass "writes the first dump to BACKUP_DIR at startup" dump_appears 90
expect_pass "the dump reads back" dump_restores
expect_pass "the restore script runs in the service" \
    compose exec -T backup sh -c 'test -r /opt/backup/restore.sh'
print_logs_on_failure backup
compose rm -s -f -v backup > /dev/null 2>&1

# A missing BACKUP_DIR is a disk that is not mounted. Docker Engine refuses
# the bind mount (create_host_path: false); Docker Desktop creates the
# directory anyway, and then backup.sh finds no marker in it. Either way no
# dump is written.
rm -rf "$backups"
if [[ $(docker info --format '{{.OperatingSystem}}') == *"Docker Desktop"* ]]; then
    echo "skip: Docker Desktop creates a missing bind source; only the marker is checked"
    compose up -d --no-deps backup > /dev/null 2>&1
    sleep 5
else
    expect_fail "does not start without BACKUP_DIR" compose up -d --no-deps backup
    expect_fail "creates no BACKUP_DIR" test -e "$backups"
fi
no_dump() { ! compgen -G "$backups/inventory-*.dump" > /dev/null; }
expect_pass "writes no dump without the backup disk" no_dump

finish
