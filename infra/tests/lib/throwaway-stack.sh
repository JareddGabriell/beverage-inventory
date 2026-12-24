#!/usr/bin/env bash
# A throwaway copy of the stack of infra/docker-compose.yml (#70), for the
# tests of its services. Source it after testlib.sh. It runs the compose file
# under its own project name, with generated secrets, no published port and
# no fixed container name, so it runs beside any other stack on the machine,
# and removes the project and its volumes on exit. Needs Docker and openssl.
#
# The backup directory of the stack is $stack_tmp/backups, with the marker of
# the second medium.

stack_infra=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
stack_project="bi-stack-test-$$"
stack_tmp=$(mktemp -d)

# host_path <path>: the path as Docker on this machine reads it from a file
# (Git Bash on Windows rewrites paths only in arguments).
host_path() {
    if command -v cygpath > /dev/null; then cygpath -m "$1"; else printf '%s\n' "$1"; fi
}

compose() {
    docker compose -p "$stack_project" --project-directory "$stack_infra" \
        -f "$stack_infra/docker-compose.yml" -f "$stack_tmp/override.yml" \
        --env-file "$stack_tmp/test.env" --profile prod "$@"
}

stop_stack() {
    compose down -v --remove-orphans > /dev/null 2>&1
    rm -rf "$stack_tmp"
}

# Generated values only: the secret scanner must find no credential here.
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$stack_tmp/jwt.pem" 2> /dev/null
one_line() { grep -v -- '-----' | tr -d '\r\n'; }
mkdir -p "$stack_tmp/backups"
touch "$stack_tmp/backups/.beverage-inventory-backups"
{
    printf 'POSTGRES_DB=inventory\nPOSTGRES_USER=inventory\n'
    printf 'POSTGRES_PASSWORD=%s\n' "$(openssl rand -hex 16)"
    printf 'JWT_PRIVATE_KEY=%s\n' "$(one_line < "$stack_tmp/jwt.pem")"
    printf 'JWT_PUBLIC_KEY=%s\n' "$(openssl pkey -in "$stack_tmp/jwt.pem" -pubout | one_line)"
    printf 'SMTP_HOST=smtp.invalid\nSMTP_PORT=587\nSMTP_USERNAME=test\n'
    printf 'SMTP_PASSWORD=%s\n' "$(openssl rand -hex 16)"
    printf 'SMTP_FROM=estoque@beverage-inventory.test\n'
    printf 'BACKUP_DIR=%s\nBACKUP_KEEP=14\n' "$(host_path "$stack_tmp/backups")"
} > "$stack_tmp/test.env"
rm -f "$stack_tmp/jwt.pem"
cat > "$stack_tmp/override.yml" << 'EOF'
services:
  db:
    container_name: !reset null
    ports: !reset []
  server:
    ports: !reset []
EOF

# health_becomes <service> <status> <seconds>: waits until Docker reports
# that health status for the service's container. Fails at once when the
# service has no container (a stopped one still counts).
health_becomes() {
    local deadline=$((SECONDS + $3)) id status
    id=$(compose ps -a -q "$1" 2> /dev/null)
    if [[ -z $id ]]; then
        echo "service $1 has no container"
        return 1
    fi
    while ((SECONDS < deadline)); do
        status=$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$id")
        [[ $status == "$2" ]] && return 0
        sleep 2
    done
    echo "health of $1 is '${status}', expected '$2' within $3 s"
    return 1
}

# print_logs_on_failure <service>: the service's last log lines, when a test failed.
print_logs_on_failure() {
    ((TESTS_FAILED > 0)) || return 0
    echo "$1 log:"
    compose logs --no-color --tail 40 "$1" 2>&1 | sed 's/^/      /'
}
