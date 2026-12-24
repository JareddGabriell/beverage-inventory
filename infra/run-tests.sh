#!/usr/bin/env bash
# Runs every infra/tests/*.test.sh: the .env.example check, the health check
# of the server service and the backup and restore scripts (#70). All but the
# first need Docker: they start throwaway containers under their own Compose
# project names, publish no port and remove what they started.
# Used by the CI compose-validate job (.github/workflows/ci.yml).
set -uo pipefail

here=$(cd "$(dirname "$0")" && pwd)
status=0

for test in "$here"/tests/*.test.sh; do
    name=infra/tests/${test##*/}
    if output=$(bash "$test" 2>&1); then
        echo "PASS ${name} ($(tail -n 1 <<< "$output"))"
    else
        status=1
        echo "FAIL ${name}"
        printf '%s\n' "$output" | grep -v '^ok:' | sed 's/^/    /'
    fi
done
exit "$status"
