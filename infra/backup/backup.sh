#!/usr/bin/env bash
# Writes one pg_dump of the database to the second medium and applies the
# retention (#70, docs/deployment.md). Runs in the backup service of
# infra/docker-compose.yml, which mounts it at /opt/backup.
#
# Usage: backup.sh            a dump now
#        backup.sh --if-due   a dump only when the newest is 24 hours old or
#                             more, or there is none (the daily run of
#                             schedule.sh)
#
# Environment: PGHOST, PGUSER, PGPASSWORD and PGDATABASE (libpq), BACKUP_DIR
# (the mount point of the second medium) and BACKUP_KEEP (how many dumps to
# keep). Dumps are named inventory-<local time>.dump, in the custom format of
# pg_dump, which restore.sh reads. Log lines name files only: no value of the
# environment, no data.
set -euo pipefail

marker=.beverage-inventory-backups
dir=${BACKUP_DIR:?BACKUP_DIR is not set}
keep=${BACKUP_KEEP-}

fail() { echo "backup: $*" >&2; exit 1; }

[[ $keep =~ ^[1-9][0-9]*$ ]] || fail "BACKUP_KEEP must be a whole number of 1 or more"
# LANDMINE: the marker is the only proof that $dir is the second medium. An
# external disk that is not mounted leaves an empty mount point on the system
# disk, and a dump written there dies with the disk it was meant to survive.
[[ -f $dir/$marker ]] || fail "no $marker in $dir: is the backup disk mounted? See docs/deployment.md"

if [[ ${1-} == --if-due ]]; then
    # -mmin -1440: written less than 24 hours ago.
    if [[ -n $(find "$dir" -maxdepth 1 -name 'inventory-*.dump' -mmin -1440 | head -n 1) ]]; then
        exit 0
    fi
elif [[ $# -gt 0 ]]; then
    echo "usage: backup.sh [--if-due]" >&2
    exit 2
fi

name="inventory-$(date +%Y%m%dT%H%M%S).dump"
[[ ! -e $dir/$name ]] || fail "$name already exists"
partial="$dir/.$name.partial"
trap 'rm -f "$partial"' EXIT

# The dump is written under a hidden name and renamed once complete, so a dump
# cut short (a full disk, a lost connection) never counts as a backup.
pg_dump --format=custom --file="$partial" || fail "pg_dump failed, $name not written"
pg_restore --list "$partial" > /dev/null || fail "the dump does not read back, $name not written"
mv "$partial" "$dir/$name"
echo "backup: wrote $name ($(wc -c < "$dir/$name") bytes)"

# Retention by count, newest first by modification time, and only after a
# dump succeeded: a failure that lasts for weeks never deletes the last good
# dump, as an age limit would.
find "$dir" -maxdepth 1 -name 'inventory-*.dump' -exec ls -1t {} + |
    tail -n +$((keep + 1)) |
    while IFS= read -r old; do
        rm -f "$old"
        echo "backup: removed ${old##*/} (keeping the newest $keep)"
    done
