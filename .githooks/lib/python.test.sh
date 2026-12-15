#!/usr/bin/env bash
# Tests for find_python (python.sh) and for its use in run-tests.sh. The
# interpreters are fakes, so the result does not depend on this machine.
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=testlib.sh
source "$here/testlib.sh"
# shellcheck source=python.sh
source "$here/python.sh"

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# fake <set> <name> <version>: an interpreter that answers the version probe.
# Like the Windows launcher, `py` answers only when it is called with -3.
fake() {
    mkdir -p "$tmp/$1"
    {
        printf '#!/bin/bash\n'
        # shellcheck disable=SC2016  # $1 belongs to the generated script
        [[ $2 == py ]] && printf '[[ $1 == -3 ]] || exit 1\n'
        printf 'printf %%s %s\n' "$3"
    } > "$tmp/$1/$2"
    chmod +x "$tmp/$1/$2"
}
# store_alias <set> <name>: on PATH but does not run, like the Microsoft Store
# execution alias on Windows.
store_alias() {
    mkdir -p "$tmp/$1"
    printf '#!/bin/bash\necho "Python was not found; run without arguments to install from the Microsoft Store." >&2\nexit 49\n' > "$tmp/$1/$2"
    chmod +x "$tmp/$1/$2"
}
# select_from <set>: runs find_python with only the fakes of <set> on PATH.
select_from() {
    PATH="$tmp/$1" find_python || return
    echo "selected: ${PYTHON[*]};"
}
selects() { # selects <interpreter> <description> <set>
    expect_output_contains "selected: $1 -X utf8;" "$2" select_from "$3"
}

fake all python3 3.12
fake all python 3.13
fake all py 3.14
selects python3 "python3 comes first" all

fake no-python3 python 3.13
fake no-python3 py 3.14
selects python "python when there is no python3 (python.org on Windows)" no-python3

fake only-py py 3.13
selects "py -3" "py -3 when it is the only one" only-py

store_alias alias python3
store_alias alias python
fake alias py 3.13
selects "py -3" "an alias that does not run is skipped" alias

fake old-first python3 3.11
fake old-first python 3.12
selects python "a version older than 3.12 is skipped" old-first

fake next-major python3 4.0
selects python3 "a later major version is accepted" next-major

mkdir "$tmp/none"
expect_fail "no interpreter at all fails" select_from none

fake unusable python3 3.9
store_alias unusable python
expect_fail "no usable interpreter fails" select_from unusable
expect_output_contains "Python 3.12 or later is required" "the message names the required version" select_from unusable
expect_output_contains "python3: version 3.9 is too old" "the message reports an old version" select_from unusable
expect_output_contains "python: on PATH but does not run" "the message reports an alias" select_from unusable
expect_output_contains "py -3: not found" "the message reports a missing command" select_from unusable

# The runner, in a throwaway repository with one passing test. Its other tools
# (git, grep, sed) come from the real PATH, so every candidate is shadowed.
repo=$(make_repo)
trap 'rm -rf "$tmp" "$repo"' EXIT
mkdir -p "$repo/.githooks/lib" "$repo/.githooks/checks"
cp "$here/../run-tests.sh" "$repo/.githooks/"
cp "$here/python.sh" "$repo/.githooks/lib/"
printf 'echo "1 run, 0 failed"\n' > "$repo/.githooks/checks/stub.test.sh"
run_tests_with() { (cd "$repo" && PATH="$tmp/$1:$PATH" .githooks/run-tests.sh); }
# pre-push discards the stdout of the runner, so only stderr reaches the user.
run_tests_stderr() { { run_tests_with "$1" > /dev/null; } 2>&1; }

expect_pass "run-tests.sh passes when only py -3 is usable" run_tests_with alias
store_alias broken python3
store_alias broken python
store_alias broken py
expect_fail "run-tests.sh fails without a usable interpreter" run_tests_with broken
expect_output_contains "Python 3.12 or later is required" "run-tests.sh explains it on stderr" run_tests_stderr broken

finish
