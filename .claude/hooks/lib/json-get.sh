#!/usr/bin/env bash
# json_get <dotted.path>: reads JSON on stdin and prints the value at the path
# ("" when missing, "true"/"false" for booleans). Returns non-zero when no
# parser is available or the input is not valid JSON.
#
# Tries jq, then Python 3.12 or later, then perl with JSON::PP, because no
# single one is guaranteed everywhere (Fedora splits JSON::PP out of perl; Git
# for Windows ships perl but not jq or Python). JSON_GET_BACKEND=jq|python3|perl
# forces one backend; the tests use it to cover every fallback. The python3
# backend runs whichever interpreter find_python selects, not only `python3`.
#
# LANDMINE: a backend that is present but cannot run must be skipped, not
# selected. On Windows, `python3` is often the Microsoft Store execution alias:
# it is on PATH, prints "Python was not found" and exits non-zero. Selecting it
# (or any broken jq) would make json_get fail, and the fail-closed
# protect-tracked-file hook would then block every edit. So each backend has to
# run before it is trusted: jq and perl parse a tiny JSON document, and
# find_python asks each interpreter for its version.
# shellcheck source=../../../.githooks/lib/python.sh
source "$(dirname "${BASH_SOURCE[0]}")/../../../.githooks/lib/python.sh"

json_backend_usable() {
    case $1 in
        jq) command -v jq > /dev/null 2>&1 && printf '{}' | jq -e . > /dev/null 2>&1 ;;
        python3) find_python 2> /dev/null ;;
        perl) perl -MJSON::PP -e 'JSON::PP->new->decode("{}")' > /dev/null 2>&1 ;;
        *) return 1 ;;
    esac
}

json_get() {
    local path=$1 input backend=${JSON_GET_BACKEND:-}
    input=$(cat)
    if [[ ${backend:-jq} == jq ]] && json_backend_usable jq; then
        printf '%s' "$input" | jq -r --arg p "$path" \
            'getpath($p | split(".")) | if . == null then "" else tostring end'
        return
    fi
    if [[ ${backend:-python3} == python3 ]] && json_backend_usable python3; then
        printf '%s' "$input" | "${PYTHON[@]}" -I -c '
import json, sys
value = json.load(sys.stdin)
for key in sys.argv[1].split("."):
    value = value.get(key) if isinstance(value, dict) else None
if value is None:
    value = ""
elif isinstance(value, bool):
    value = "true" if value else "false"
sys.stdout.write(str(value))' "$path"
        return
    fi
    if [[ ${backend:-perl} == perl ]] && json_backend_usable perl; then
        printf '%s' "$input" | perl -MJSON::PP -0777 -e '
            binmode STDOUT, ":encoding(UTF-8)";
            my $v = JSON::PP->new->utf8->decode(<STDIN>);
            for my $k (split /\./, $ARGV[0]) { $v = ref $v eq "HASH" ? $v->{$k} : undef }
            print !defined $v ? "" : JSON::PP::is_bool($v) ? ($v ? "true" : "false") : $v;' "$path"
        return
    fi
    echo "json_get: no JSON parser found (install jq, or Python 3.12 or later)" >&2
    return 127
}
