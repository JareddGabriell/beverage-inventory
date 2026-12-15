#!/usr/bin/env bash
# Tests for palette.py. Fixtures are built by png_fixture.py from flat
# rectangles, so every expected color and share is known.
here=$(cd "$(dirname "$0")" && pwd)
root=$(git -C "$here" rev-parse --show-toplevel)
# shellcheck source=../../../../.githooks/lib/testlib.sh
source "$root/.githooks/lib/testlib.sh"
# shellcheck source=../../../../.githooks/lib/python.sh
source "$root/.githooks/lib/python.sh"
find_python || exit 1

palette() { "${PYTHON[@]}" -I "$here/palette.py" "$@"; }
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
# fixture <name> <png_fixture arguments...>: writes $tmp/<name>.png
fixture() {
    local name=$1
    shift
    mkdir -p "$(dirname "$tmp/$name")"
    "${PYTHON[@]}" -I "$here/png_fixture.py" "$tmp/$name.png" "$@" || echo "fixture ${name} failed"
}
# same_output <description> <command A> -- <command B>
same_output() {
    local description=$1 a=() b=()
    shift
    while [[ $1 != -- ]]; do a+=("$1"); shift; done
    shift
    b=("$@")
    TESTS_RUN=$((TESTS_RUN + 1))
    if [[ "$("${a[@]}" 2>&1)" == "$("${b[@]}" 2>&1)" ]]; then
        echo "ok:   ${description}"
    else
        TESTS_FAILED=$((TESTS_FAILED + 1))
        echo "FAIL: ${description} (outputs differ)"
    fi
}

three=(100 100 '#FFFFFF' --rect '0,0,100,30,#006D3A' --rect '0,90,100,10,#1A1A1A')
fixture base "${three[@]}"
expect_pass "reads a plain RGB PNG" palette "$tmp/base.png"
expect_output_contains "| 1 | #FFFFFF | 60.0% | 1 |" "most frequent color first, with its share" palette "$tmp/base.png"
expect_output_contains "| 2 | #006D3A | 30.0% | 1 |" "second color" palette "$tmp/base.png"
expect_output_contains "| 3 | #1A1A1A | 10.0% | 1 |" "third color" palette "$tmp/base.png"
expect_output_contains "Color profile: untagged, read as sRGB" "untagged image read as sRGB" palette "$tmp/base.png"
expect_output_contains "Values are sampled from pixels." "output says the values are sampled" palette "$tmp/base.png"
expect_output_contains '"values": "sampled"' "--format json marks the values as sampled" palette --format json "$tmp/base.png"
expect_output_contains '"share": 30.0' "--format json gives the shares" palette --format json "$tmp/base.png"

# Row filters: the same image written with every filter decodes to the same palette.
mixed=(40 24 '#FFFFFF' --rect '3,2,17,9,#006D3A' --rect '21,5,11,15,#E8F5E9' --rect '0,20,40,4,#1A1A1A' --rect '9,13,6,6,#B3261E')
# The same file name in three folders, because the output names the file.
fixture none/mixed "${mixed[@]}" --filters 0
fixture filtered/mixed "${mixed[@]}" --filters 1,2,3,4
fixture shifted/mixed "${mixed[@]}" --filters 4,3,2,1,0
expect_output_contains "| 5 | #B3261E |" "the filter fixture has five colors" palette "$tmp/none/mixed.png"
same_output "Sub, Up, Average and Paeth filters decode like no filter" \
    palette --format json "$tmp/none/mixed.png" -- palette --format json "$tmp/filtered/mixed.png"
same_output "filters in another order decode the same" \
    palette --format json "$tmp/none/mixed.png" -- palette --format json "$tmp/shifted/mixed.png"

# Pseudo-random pixels from a few colors: neighbors differ in every way, so
# every branch of the Paeth predictor is taken. A wrong byte makes a new color.
noise=(24 24 '#FFFFFF' --noise '#000000,#1E1E1E,#3C3C3C,#5A5A5A,#006D3A,#B3261E')
fixture none/noise "${noise[@]}" --filters 0
fixture paeth/noise "${noise[@]}" --filters 4
fixture average/noise "${noise[@]}" --filters 3
fixture sub/noise "${noise[@]}" --filters 1,2
expect_output_contains "| 6 |" "the noise fixture has six colors" palette --threshold 0 --min-share 0 "$tmp/none/noise.png"
for filter in paeth average sub; do
    same_output "${filter} filter on noise decodes like no filter" \
        palette --format json --threshold 0 --min-share 0 "$tmp/none/noise.png" -- \
        palette --format json --threshold 0 --min-share 0 "$tmp/${filter}/noise.png"
done

# Color types.
fixture palette-type "${three[@]}" --color-type 3 --filters 1
expect_output_contains "| 2 | #006D3A | 30.0% | 1 |" "palette (indexed) PNG" palette "$tmp/palette-type.png"
fixture gray 10 10 '#808080' --rect '0,0,10,5,#202020' --color-type 0 --filters 4
expect_output_contains "| 1 | #202020 | 50.0% | 1 |" "grayscale PNG" palette "$tmp/gray.png"
fixture rgba "${three[@]}" --color-type 6 --alpha '0,90,100,10,128' --filters 3
expect_output_contains "skipped (not opaque): 1000" "RGBA: pixels that are not opaque are skipped" palette "$tmp/rgba.png"
expect_output_contains "| 2 | #006D3A | 33.3% | 1 |" "RGBA: shares count opaque pixels only" palette "$tmp/rgba.png"
fixture gray-alpha 10 10 '#808080' --color-type 4 --alpha '0,0,10,2,0' --filters 2
expect_output_contains "skipped (not opaque): 20" "gray with alpha" palette "$tmp/gray-alpha.png"

# Grouping.
fixture near 100 100 '#FFFFFF' --rect '0,0,100,10,#FEFEFE' --rect '0,70,100,30,#F2F2F2'
expect_output_contains "| 1 | #FFFFFF | 70.0% | 2 |" "a color within the threshold joins the group" palette "$tmp/near.png"
expect_output_contains "| 2 | #F2F2F2 | 30.0% | 1 |" "a surface tone 4.5 apart stays its own color" palette "$tmp/near.png"
expect_output_contains "| 1 | #FFFFFF | 100.0% | 3 |" "--threshold widens the groups" palette --threshold 10 "$tmp/near.png"
fixture specks 100 100 '#FFFFFF' --rect '0,0,1,1,#FF0000' --rect '0,50,100,50,#000000'
expect_output_contains "| | other | 0.0% | |" "a color under 0.01% of the pixels is not a group" palette "$tmp/specks.png"

# Options.
expect_output_contains "| 1 | #006D3A | 100.0% | 1 |" "--region samples only the rectangle" palette --region 0,0,100,30 "$tmp/base.png"
expect_output_contains "region 0,0,100,30" "--region is reported" palette --region 0,0,100,30 "$tmp/base.png"
expect_output_contains "| | other | 10.0% | |" "--min-share hides small colors and counts them as other" palette --min-share 15 "$tmp/base.png"
expect_output_contains "| | other | 40.0% | |" "--colors limits the table" palette --colors 1 "$tmp/base.png"
expect_output_contains "Pixels sampled: 2500" "--step reads one pixel in N along each axis" palette --step 2 "$tmp/base.png"
expect_status 2 "--region outside the image" palette --region 50,50,60,60 "$tmp/base.png"
expect_status 2 "--region with three numbers" palette --region 1,2,3 "$tmp/base.png"
expect_status 2 "unknown option" palette --bogus "$tmp/base.png"
expect_status 2 "no image" palette
expect_status 2 "non-numeric option" palette --colors many "$tmp/base.png"

# Color profiles. The iCCP name is "Profile"; detection reads the description inside.
fixture p3 10 10 '#EA3323' --icc-desc "Display P3"
expect_output_contains "Color profile: Display P3, converted to sRGB" "Display P3 profile detected" palette "$tmp/p3.png"
expect_output_contains "| 1 | #FF0000 | 100.0% | 1 |" "Display P3 converted: P3 234,51,35 is sRGB red" palette "$tmp/p3.png"
fixture p3-v2 10 10 '#EA3323' --icc-desc "Display P3" --icc-tag desc
expect_output_contains "| 1 | #FF0000 |" "Display P3 in an ICC v2 desc tag" palette "$tmp/p3-v2.png"
fixture srgb-profile 10 10 '#EA3323' --icc-desc "sRGB IEC61966-2.1"
expect_output_contains "| 1 | #EA3323 |" "sRGB profile: values unchanged" palette "$tmp/srgb-profile.png"
expect_output_contains "Color profile: sRGB" "sRGB profile reported" palette "$tmp/srgb-profile.png"
fixture other-profile 10 10 '#EA3323' --icc-desc "Color LCD"
expect_output_contains "Color LCD, NOT converted" "unknown profile reported, not converted" palette "$tmp/other-profile.png"

# Inputs that are refused.
printf 'GIF89a' > "$tmp/not.png"
expect_fail "not a PNG" palette "$tmp/not.png"
expect_output_contains "convert it first" "not a PNG: says how to convert" palette "$tmp/not.png"
fixture deep 4 4 '#FFFFFF' --depth 16
expect_fail "16-bit PNG" palette "$tmp/deep.png"
fixture interlaced 4 4 '#FFFFFF' --interlace
expect_fail "interlaced PNG" palette "$tmp/interlaced.png"
expect_fail "missing file" palette "$tmp/missing.png"
fixture clear 4 4 '#FFFFFF' --color-type 6 --alpha '0,0,4,4,0'
expect_fail "no opaque pixels" palette "$tmp/clear.png"

finish
