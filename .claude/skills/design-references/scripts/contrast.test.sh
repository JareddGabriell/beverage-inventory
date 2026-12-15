#!/usr/bin/env bash
# Tests for contrast.py. Expected ratios match the WCAG 2.x formula; the
# #767676 and #777777 cases are the usual reference points for 4.5:1 on white.
here=$(cd "$(dirname "$0")" && pwd)
root=$(git -C "$here" rev-parse --show-toplevel)
# shellcheck source=../../../../.githooks/lib/testlib.sh
source "$root/.githooks/lib/testlib.sh"
# shellcheck source=../../../../.githooks/lib/python.sh
source "$root/.githooks/lib/python.sh"
find_python || exit 1

contrast() { "${PYTHON[@]}" -I "$here/contrast.py" "$@"; }
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# Pairs on the command line.
expect_pass "black on white passes" contrast '#000000' '#FFFFFF'
expect_output_contains "| 21.00:1 | 4.5:1 (text) | pass |" "black on white is 21:1" contrast '#000000' '#FFFFFF'
expect_output_contains "| 4.54:1 | 4.5:1 (text) | pass |" "#767676 on white passes for text" contrast '#767676' '#FFFFFF'
expect_fail "#777777 on white fails for text" contrast '#777777' '#FFFFFF'
expect_output_contains "| 4.47:1 |" "ratio truncated, not rounded up (4.478 shows as 4.47)" contrast '#777777' '#FFFFFF'
expect_output_contains "| FAIL |" "a failing pair says FAIL" contrast '#777777' '#FFFFFF'
expect_output_contains "| 4.54:1 |" "order of the pair does not matter" contrast '#FFFFFF' '#767676'
expect_output_contains "| #FFFFFF | #000000 |" "3-digit hex expanded" contrast '#fff' '000'
expect_pass "--kind ui: 3.03:1 meets 3:1" contrast --kind ui '#949494' '#FFFFFF'
expect_fail "--kind text: 3.03:1 fails 4.5:1" contrast '#949494' '#FFFFFF'
expect_output_contains "3:1 (large)" "--kind large uses 3:1" contrast --kind large '#949494' '#FFFFFF'
expect_fail "one failing pair among several fails the run" contrast '#000000' '#FFFFFF' '#777777' '#FFFFFF'

# Pairs file.
cat > "$tmp/pairs.txt" << 'EOF'
# role pairs, light scheme
onPrimary/primary   #FFFFFF #006D3A
outline/surface     #949494 #FFFFFF ui

onSurface/surface   #1A1A1A #FFFFFF text
EOF
expect_pass "pairs file: every pair passes" contrast --pairs "$tmp/pairs.txt"
expect_output_contains "| onPrimary/primary | #FFFFFF | #006D3A | 6.46:1 | 4.5:1 (text) | pass |" "pairs file: label and ratio" contrast --pairs "$tmp/pairs.txt"
expect_output_contains "| outline/surface | #949494 | #FFFFFF | 3.03:1 | 3:1 (ui) | pass |" "pairs file: kind per line" contrast --pairs "$tmp/pairs.txt"
expect_fail "pairs file: --kind sets the default kind" contrast --kind text --pairs - < <(printf 'a #949494 #FFFFFF\n')
expect_pass "pairs file from stdin" pipe_to "x #000000 #FFFFFF" contrast --pairs -
printf 'bad #000000\n' > "$tmp/bad.txt"
expect_status 2 "pairs file: line with two fields" contrast --pairs "$tmp/bad.txt"
printf '# nothing\n' > "$tmp/empty.txt"
expect_status 2 "pairs file without pairs" contrast --pairs "$tmp/empty.txt"
expect_status 2 "pairs file that does not exist" contrast --pairs "$tmp/missing.txt"

# Adjusting a color.
adjusted() { contrast "$@" | tail -n 1 | cut -d '|' -f 6 | tr -d ' '; }
expect_output_contains "| #4CAF50 | #FFFFFF | 2.77:1 | 4.5:1 (text) | #1D882C | 4.55:1 |" \
    "--adjust darkens a light green on white" contrast --adjust '#4CAF50' '#FFFFFF'
expect_pass "--adjust: the adjusted color passes" contrast "$(adjusted --adjust '#4CAF50' '#FFFFFF')" '#FFFFFF'
expect_output_contains "#45A84A | 3.02:1" "--adjust with --kind large needs a smaller change" contrast --kind large --adjust '#4CAF50' '#FFFFFF'
expect_pass "--adjust lightens on a dark background" contrast "$(adjusted --adjust '#1D882C' '#121212')" '#121212'
expect_output_contains "(already meets it)" "--adjust keeps a color that already passes" contrast --adjust '#1D882C' '#FFFFFF'

# Usage errors.
expect_status 2 "no arguments" contrast
expect_status 2 "odd number of colors" contrast '#000000'
expect_status 2 "not a hex color" contrast '#GG0000' '#FFFFFF'
expect_status 2 "unknown kind" contrast --kind huge '#000000' '#FFFFFF'
expect_status 2 "--adjust with one color" contrast --adjust '#000000'

finish
