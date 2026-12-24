#!/usr/bin/env bash
# Tests for the server service of infra/docker-compose.yml (#70): Docker
# reports it healthy only while /q/health reports the database.
# Builds the server image (server/Dockerfile) and starts db and server in a
# throwaway stack (lib/throwaway-stack.sh). Needs Docker and openssl.
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=../../.githooks/lib/testlib.sh
source "$here/../../.githooks/lib/testlib.sh"
# shellcheck source=lib/throwaway-stack.sh
source "$here/lib/throwaway-stack.sh"
trap stop_stack EXIT

echo "building the server image (the first build downloads the Gradle dependencies)"
compose build server > "$stack_tmp/build.log" 2>&1 || tail -n 40 "$stack_tmp/build.log"
compose up -d server > "$stack_tmp/up.log" 2>&1 || cat "$stack_tmp/up.log"

expect_pass "server is healthy with the database up" health_becomes server healthy 240
compose stop db > /dev/null 2>&1
expect_pass "server turns unhealthy when the database stops" health_becomes server unhealthy 120
compose start db > /dev/null 2>&1
expect_pass "server is healthy again once the database is back" health_becomes server healthy 120

print_logs_on_failure server
finish
