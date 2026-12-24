#!/usr/bin/env bash
# Restores a dump of backup.sh in place of the database (#70,
# docs/deployment.md). Run it in the backup service, with the server stopped:
#
#   docker compose --profile prod stop server
#   docker compose --profile prod run --rm --entrypoint bash backup \
#       /opt/backup/restore.sh /backups/inventory-<time>.dump
#   docker compose --profile prod start server
#
# The dump goes first into a new database. Only when every object restored is
# that database renamed to PGDATABASE, and the database it replaces is kept as
# <PGDATABASE>_before_restore_<time>: drop it once the restore is checked. A
# failure at any step leaves PGDATABASE as it was.
#
# Environment: PGHOST, PGUSER, PGPASSWORD and PGDATABASE (libpq). PGUSER must
# be allowed to create databases: POSTGRES_USER of the db service is.
set -euo pipefail

if [[ $# -ne 1 ]]; then
    echo "usage: restore.sh <dump file>" >&2
    exit 2
fi
dump=$1
target=${PGDATABASE:?PGDATABASE is not set}
restoring="${target}_restoring"
kept="${target}_before_restore_$(date +%Y%m%dT%H%M%S)"

fail() { echo "restore: $*" >&2; exit 1; }

# Statements on the maintenance database, which stays free while PGDATABASE
# is renamed. Names travel as psql variables, quoted by :"name", never pasted
# into the SQL.
admin() {
    psql -X -q -d postgres -v ON_ERROR_STOP=1 \
        -v target="$target" -v restoring="$restoring" -v kept="$kept"
}
drop_restoring() { admin <<< 'DROP DATABASE IF EXISTS :"restoring";' || true; }

[[ -f $dump ]] || fail "no file $dump"
pg_restore --list "$dump" > /dev/null 2>&1 || fail "$dump is not a dump of backup.sh"

# A database left by an interrupted restore is dropped first.
admin <<< 'DROP DATABASE IF EXISTS :"restoring"; CREATE DATABASE :"restoring";' ||
    fail "could not create the database $restoring"
if ! pg_restore --dbname="$restoring" --exit-on-error --single-transaction --no-owner "$dump"; then
    drop_restoring
    fail "the dump did not restore; $target is unchanged"
fi

# LANDMINE: a database is renamed only with no session on it. The server keeps
# a connection pool open, so it must be stopped first; the restore never ends
# other sessions itself.
if ! admin <<< 'ALTER DATABASE :"target" RENAME TO :"kept";'; then
    drop_restoring
    fail "could not rename $target, most likely because of open sessions. Stop the server first (docker compose --profile prod stop server); $target is unchanged"
fi
if ! admin <<< 'ALTER DATABASE :"restoring" RENAME TO :"target";'; then
    admin <<< 'ALTER DATABASE :"kept" RENAME TO :"target";' || true
    drop_restoring
    fail "could not put the restored database in place; $target is unchanged"
fi
echo "restore: $target restored from ${dump##*/}; the replaced database is kept as $kept"
