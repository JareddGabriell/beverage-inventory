#!/usr/bin/env bash
# Tests for lib/json-get.sh, once per available backend.
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=../../.githooks/lib/testlib.sh
source "$here/../../.githooks/lib/testlib.sh"
# shellcheck source=lib/json-get.sh
source "$here/lib/json-get.sh"

payload='{"tool_input":{"file_path":"/repo/server/V1__init.sql"},"stop_hook_active":true,"n":{"off":false}}'
get() { printf '%s' "$payload" | JSON_GET_BACKEND=$1 json_get "$2"; }
is() { [[ $(get "$1" "$2") == "$3" ]]; }

invalid_json_fails() { ! (printf 'not json' | JSON_GET_BACKEND=$1 json_get a 2> /dev/null); }

backends=()
json_backend_usable jq && backends+=(jq)
json_backend_usable python3 && backends+=(python3)
json_backend_usable perl && backends+=(perl)
expect_pass "at least one JSON backend is available" test "${#backends[@]}" -gt 0

for b in "${backends[@]}"; do
    expect_pass "$b: nested string" is "$b" tool_input.file_path /repo/server/V1__init.sql
    expect_pass "$b: true boolean" is "$b" stop_hook_active true
    expect_pass "$b: false boolean" is "$b" n.off false
    expect_pass "$b: missing key is empty" is "$b" tool_input.nope ""
    expect_pass "$b: path through a non-object is empty" is "$b" tool_input.file_path.x ""
    expect_pass "$b: invalid JSON fails" invalid_json_fails "$b"
done
echo "backends tested: ${backends[*]}"

# A python3 or jq that exists on PATH but does not run -- like the Microsoft
# Store execution alias on Windows, which prints a message and exits non-zero --
# must not be selected. json_get falls through to the next working backend.
# Proven with perl: it is the only working backend left once python3 and jq are
# shadowed, so a correct answer can only have come from it.
fake_bin=$(mktemp -d)
trap 'rm -rf "$fake_bin"' EXIT
printf '#!/usr/bin/env bash\necho "Python was not found; run without arguments to install from the Microsoft Store." >&2\nexit 9009\n' > "$fake_bin/python3"
printf '#!/usr/bin/env bash\nexit 127\n' > "$fake_bin/jq"
chmod +x "$fake_bin/python3" "$fake_bin/jq"
falls_through_to_perl() {
    local got
    got=$(printf '%s' "$payload" | PATH="$fake_bin:$PATH" JSON_GET_BACKEND='' json_get tool_input.file_path)
    [[ $got == /repo/server/V1__init.sql ]]
}
if perl -MJSON::PP -e 1 > /dev/null 2>&1; then
    expect_pass "a broken python3 and jq fall through to perl" falls_through_to_perl
else
    echo "skip: broken-backend fallthrough needs perl"
fi

finish
