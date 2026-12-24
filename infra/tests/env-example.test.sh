#!/usr/bin/env bash
# Tests for infra/.env.example (#70): it lists every variable that the
# production stack needs, and it never holds a secret value.
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=../../.githooks/lib/testlib.sh
source "$here/../../.githooks/lib/testlib.sh"
infra="$here/.."
example="$infra/.env.example"
compose="$infra/docker-compose.yml"

# Names listed in the example file, one per line: NAME=value lines only.
listed_names() { sed -n 's/^\([A-Z][A-Z0-9_]*\)=.*/\1/p' "$example"; }

# lists <name>: the example file has a NAME= line.
lists() { listed_names | grep -qx "$1"; }

# is_empty <name>: the example file gives the name no value.
is_empty() { grep -qx "$1=" "$example"; }

# Variables of the server (server/README.md), the database and the backups.
for name in POSTGRES_DB POSTGRES_USER POSTGRES_PASSWORD \
    JWT_PRIVATE_KEY JWT_PUBLIC_KEY \
    SMTP_HOST SMTP_PORT SMTP_USERNAME SMTP_PASSWORD SMTP_FROM \
    MANAGER_INSTALL_CODE BACKUP_DIR BACKUP_KEEP; do
    expect_pass "lists ${name}" lists "$name"
done

# Every variable the compose file reads is documented in the example file.
# shellcheck disable=SC2016 # a literal ${ in the pattern
while IFS= read -r name; do
    expect_pass "documents ${name}, read by docker-compose.yml" lists "$name"
done < <(grep -o '\${[A-Z][A-Z0-9_]*' "$compose" | cut -c3- | sort -u)

# Secrets and installation-specific values are left empty. Only these
# non-secret defaults may carry a value.
defaults="POSTGRES_DB POSTGRES_USER SMTP_PORT BACKUP_KEEP"
for name in $(listed_names); do
    [[ " $defaults " == *" $name "* ]] && continue
    expect_pass "leaves ${name} empty" is_empty "$name"
done

finish
