#!/usr/bin/env bash
# find_python: sets the PYTHON array to the command that runs Python 3.12 or
# later: the first of python3, python and py -3 that qualifies. When none does,
# explains on stderr what each candidate answered and returns 1.
#
# Source this file, call find_python once, then run "${PYTHON[@]}" -I script.py.
#
# The name differs per system: Linux has python3, and python.org on Windows
# installs python and the py launcher, with no python3.
#
# LANDMINE: being on PATH is not enough. On Windows, python3 and python are
# often the Microsoft Store execution alias, which only prints "Python was not
# found" and exits non-zero, so each candidate has to answer its version.
# LANDMINE: -X utf8 is part of the command because Python on Windows reads and
# writes pipes in the ANSI code page by default. -I ignores PYTHONUTF8.
PYTHON=()
find_python() {
    local candidate version report=''
    local -a cmd
    for candidate in python3 python 'py -3'; do
        read -ra cmd <<< "$candidate"
        if ! command -v "${cmd[0]}" > /dev/null 2>&1; then
            report+="  ${candidate}: not found"$'\n'
        elif ! version=$("${cmd[@]}" -I -c 'import sys; sys.stdout.write("%d.%d" % sys.version_info[:2])' 2> /dev/null < /dev/null) \
            || [[ ! $version =~ ^([0-9]+)\.([0-9]+)$ ]]; then
            report+="  ${candidate}: on PATH but does not run"$'\n'
        elif ((BASH_REMATCH[1] < 3 || (BASH_REMATCH[1] == 3 && BASH_REMATCH[2] < 12))); then
            report+="  ${candidate}: version ${version} is too old"$'\n'
        else
            # shellcheck disable=SC2034  # read by the scripts that source this file
            PYTHON=("${cmd[@]}" -X utf8)
            return 0
        fi
    done
    printf 'Python 3.12 or later is required, and none was found (see docs/dev-environment.md):\n%s' "$report" >&2
    return 1
}
