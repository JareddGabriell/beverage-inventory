#!/usr/bin/env bash
# A throwaway PostgreSQL for the tests of infra/backup/ (#70). Source it after
# testlib.sh. It starts one postgres:18-alpine container, the image of the
# backup service, with a generated password and no published port, and puts
# the scripts of infra/backup/ at /opt/backup, where the service mounts them.
# The scripts run inside it, as in the service, against the database
# "inventory" and the directory /backups.

# Paths below are container paths: Git Bash on Windows must not rewrite them.
export MSYS_NO_PATHCONV=1

db_container="bi-backup-test-$$"
db_password=$(openssl rand -hex 16)

stop_throwaway_db() { docker rm -f -v "$db_container" > /dev/null 2>&1; }

# start_throwaway_db: starts the container and waits until it takes queries.
start_throwaway_db() {
    docker run -d --name "$db_container" \
        -e POSTGRES_DB=inventory -e POSTGRES_USER=inventory \
        -e POSTGRES_PASSWORD="$db_password" postgres:18-alpine > /dev/null || return 1
    local deadline=$((SECONDS + 60))
    # pg_isready answers during the init run of the entrypoint too, so wait
    # for a real query over TCP, as the scripts connect.
    until in_db psql -qtA -c 'select 1' > /dev/null 2>&1; do
        ((SECONDS < deadline)) || { echo "throwaway database did not start"; return 1; }
        sleep 1
    done
    tar -C "$(dirname "${BASH_SOURCE[0]}")/../../backup" -cf - . |
        docker exec -i "$db_container" sh -c 'mkdir -p /opt/backup && tar -C /opt/backup -xf -'
}

# in_db <command...>: runs a command in the container with the environment
# of the backup service. BACKUP_KEEP: 14 when unset.
in_db() {
    docker exec -i -e PGHOST=localhost -e PGUSER=inventory -e PGDATABASE=inventory \
        -e PGPASSWORD="$db_password" -e BACKUP_DIR=/backups -e BACKUP_KEEP="${BACKUP_KEEP-14}" \
        -e TZ=America/Sao_Paulo "$db_container" "$@"
}

# sql <query>: the result of one query on "inventory", unaligned, no header.
sql() { in_db psql -qtA -v ON_ERROR_STOP=1 -c "$1"; }

# backups_dir <command>: runs a shell command in /backups.
backups_dir() { in_db sh -c "mkdir -p /backups && cd /backups && $1"; }

# dump_count: how many dumps /backups holds.
dump_count() { backups_dir 'ls -1 | grep -c "^inventory-.*\.dump$"'; }

# LANDMINE: never leave a process running in the background of the database
# container. Postgres is its PID 1, adopts the orphan and, when it exits,
# takes it for a crashed backend and restarts every session ("untracked child
# process ... exited"). A session that has to stay open runs in a container of
# its own on the database's network, as the backup service does.

# open_session <seconds>: keeps one session on "inventory" open that long,
# until close_session. Returns once the server lists the session.
open_session() {
    docker run -d --rm --name "${db_container}-session" --network "container:${db_container}" \
        -e PGPASSWORD="$db_password" postgres:18-alpine \
        psql -h localhost -U inventory -d inventory -qtA -c "select pg_sleep($1)" > /dev/null || return 1
    local deadline=$((SECONDS + 30))
    until [[ $(session_count) -gt 0 ]]; do
        ((SECONDS < deadline)) || { echo "the session did not open"; return 1; }
        sleep 1
    done
}

# close_session: ends the session of open_session.
close_session() {
    docker rm -f -v "${db_container}-session" > /dev/null 2>&1
    in_db psql -qtA -d postgres -c "select pg_terminate_backend(pid) from pg_stat_activity where datname = 'inventory' and pid <> pg_backend_pid()" > /dev/null
}

session_count() {
    in_db psql -qtA -d postgres -c "select count(*) from pg_stat_activity where datname = 'inventory' and query like '%pg_sleep%' and pid <> pg_backend_pid()"
}
