#!/usr/bin/env bash
# Tests for styles.py, on hand-written styles files in the format that
# capture-url.mjs writes. capture-url.mjs itself needs a browser and is not
# run here (see SKILL.md).
here=$(cd "$(dirname "$0")" && pwd)
root=$(git -C "$here" rev-parse --show-toplevel)
# shellcheck source=../../../../.githooks/lib/testlib.sh
source "$root/.githooks/lib/testlib.sh"
# shellcheck source=../../../../.githooks/lib/python.sh
source "$root/.githooks/lib/python.sh"
find_python || exit 1

# Python on Windows ends lines with CRLF, which the multi-line expectations do
# not have. pipefail (testlib.sh) keeps the exit status of styles.py.
styles() { "${PYTHON[@]}" -I "$here/styles.py" "$@" | tr -d '\r'; }
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# element <hasText> <color> <background> <w> <h> <fontSize> <weight> [extra JSON fields]
element() {
    printf '{"tag":"div","hasText":%s,"color":"%s","backgroundColor":"%s","width":%s,"height":%s,' "$1" "$2" "$3" "$4" "$5"
    printf '"fontFamily":"\\"Inter\\", Arial, sans-serif","fontSize":%s,"fontWeight":"%s","lineHeight":20,' "$6" "$7"
    printf '"letterSpacing":null,"textTransform":"none","borderWidth":0,"borderColor":null,"borderRadius":null,'
    printf '"padding":[16,16,16,16],"margin":[0,0,0,0],"gap":[null,null]%s}' "${8:-}"
}
styles_file() { # styles_file <path> <viewport> <metaViewport JSON> <elements...>
    local path=$1 viewport=$2 meta=$3
    shift 3
    local IFS=,
    {
        printf '{"url":"https://example.com/","finalUrl":"https://example.com/","httpStatus":200,'
        printf '"capturedAt":"2026-12-05T12:00:00Z","viewport":"%s","viewportWidth":375,' "$viewport"
        printf '"deviceScaleFactor":2,"browser":"chromium test","metaViewport":%s,"truncated":false,' "$meta"
        printf '"cssVariables":{"--brand":"#1b6e3a","--ink":"rgb(26, 26, 26)","--radius":"12px"},'
        printf '"elements":[%s]}\n' "$*"
    } > "$path"
}

elements=(
    "$(element false 'rgb(26, 26, 26)' 'rgb(255, 255, 255)' 375 800 16 400)"
    "$(element true 'rgb(26, 26, 26)' 'rgba(0, 0, 0, 0)' 300 20 16 400)"
    "$(element true 'rgb(26, 26, 26)' 'rgba(0, 0, 0, 0)' 300 20 16 400)"
    "$(element true 'rgb(255, 255, 255)' 'rgb(27, 110, 58)' 375 56 20 600 ',"borderRadius":12')"
    "$(element true 'rgba(0, 0, 0, 0.6)' 'rgb(244 244 244 / 100%)' 343 100 14 400 ',"borderWidth":1,"borderColor":"rgb(208, 208, 208)","borderRadius":12,"padding":[12,16,12,16],"gap":[6,null]')"
    "$(element true 'oklch(0.6 0.15 145)' 'rgba(0, 0, 0, 0)' 100 20 14 400 ',"borderWidth":0,"borderColor":"rgb(255, 0, 0)"')"
)
styles_file "$tmp/mobile.json" mobile-375 '"width=device-width, initial-scale=1"' "${elements[@]}"
styles_file "$tmp/desktop.json" desktop '"width=device-width, initial-scale=1"' "${elements[@]}"
styles_file "$tmp/no-meta.json" mobile-375 null "${elements[@]}"

expect_pass "summarizes a styles file" styles "$tmp/mobile.json"
expect_output_contains "Values are exact computed styles." "says the values are exact" styles "$tmp/mobile.json"
expect_output_contains "holds for this capture." "375px capture with device-width: px = dp" styles "$tmp/mobile.json"
expect_output_contains "| Size (px = sp) |" "type sizes in sp when the conversion holds" styles "$tmp/mobile.json"
expect_output_contains "is [approx] for this capture." "desktop capture: dp is approximate" styles "$tmp/desktop.json"
expect_output_contains "is [approx] for this capture." "no meta viewport: dp is approximate" styles "$tmp/no-meta.json"
expect_output_contains "## Spacing: padding, margin and gap (px ~ dp [approx])" "approximate spacing is marked" styles "$tmp/desktop.json"

# Colors.
expect_output_contains $'| Color | Elements |\n|---|---|\n| #1A1A1A | 2 |' "text colors ranked by elements with text" styles "$tmp/mobile.json"
expect_output_contains "| #000000 at 60% opacity | 1 |" "rgba text color keeps its opacity" styles "$tmp/mobile.json"
expect_output_contains "| oklch(0.6 0.15 145) (not converted) | 1 |" "other color spaces are listed as written" styles "$tmp/mobile.json"
expect_output_contains "| #FFFFFF | 1 | 84.4% |" "backgrounds ranked by painted area" styles "$tmp/mobile.json"
expect_output_contains "| #F4F4F4 | 1 | 9.7% |" "space-separated rgb() syntax with percent alpha" styles "$tmp/mobile.json"
expect_output_contains $'|---|---|\n| #D0D0D0 | 1 |\n' "only borders with a width count" styles "$tmp/mobile.json"
# shellcheck disable=SC2016 # the backticks are Markdown in the expected output
expect_output_contains '| `--brand` | `#1b6e3a` | #1B6E3A |' "hex custom property" styles "$tmp/mobile.json"
# shellcheck disable=SC2016 # the backticks are Markdown in the expected output
expect_output_contains '| `--ink` | `rgb(26, 26, 26)` | #1A1A1A |' "rgb() custom property" styles "$tmp/mobile.json"
TESTS_RUN=$((TESTS_RUN + 1))
if styles "$tmp/mobile.json" | grep -q -- '--radius'; then
    TESTS_FAILED=$((TESTS_FAILED + 1)); echo "FAIL: custom properties that are not colors are left out"
else
    echo "ok:   custom properties that are not colors are left out"
fi

# Type, spacing and radius.
expect_output_contains "| Inter | 16 | 400 | 20 | normal | none | 2 |" "type styles grouped, first family only" styles "$tmp/mobile.json"
expect_output_contains "| Inter | 20 | 600 |" "a second type style" styles "$tmp/mobile.json"
expect_output_contains "| 16 | 22 | yes |" "spacing values counted, on the 4dp grid" styles "$tmp/mobile.json"
expect_output_contains "| 6 | 1 | no |" "a gap off the 4dp grid" styles "$tmp/mobile.json"
expect_output_contains $'|---|---|\n| 12 | 2 |' "corner radius counted" styles "$tmp/mobile.json"
expect_output_contains $'| Color | Elements |\n|---|---|\n| #1A1A1A | 2 |\n\n' "--top limits every table" styles --top 1 "$tmp/mobile.json"

# Errors.
printf 'not json' > "$tmp/bad.json"
expect_fail "invalid JSON" styles "$tmp/bad.json"
printf '{"url":"x"}' > "$tmp/no-elements.json"
expect_fail "JSON without elements" styles "$tmp/no-elements.json"
expect_fail "missing file" styles "$tmp/missing.json"
expect_status 2 "no arguments" styles
expect_status 2 "--top without a number" styles --top x "$tmp/mobile.json"

finish
