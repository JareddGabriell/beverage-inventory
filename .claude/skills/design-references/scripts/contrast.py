#!/usr/bin/env python3
"""WCAG 2.x contrast between pairs of colors, as a Markdown table.

Usage:
  contrast.py [--kind KIND] FG BG [FG BG ...]   one row per pair
  contrast.py --pairs FILE                       pairs from a file ("-" reads stdin)
  contrast.py [--kind KIND] --adjust COLOR AGAINST
                                                 nearest COLOR (same CIELAB a* and b*,
                                                 only the lightness L* changes) that
                                                 meets the minimum against AGAINST

KIND is the minimum to check, WCAG 2.x level AA:
  text   4.5:1  body text and labels (default)
  large  3:1    large text: 18pt (24px), or 14pt (18.66px) bold
  ui     3:1    UI components and meaningful graphics (SC 1.4.11)

A pairs file has one pair per line, "LABEL FG BG [KIND]", separated by
spaces; KIND defaults to --kind. Empty lines and lines starting with "#"
are ignored. Example:
  onPrimary/primary #FFFFFF #006D3A text

Colors are sRGB hex (#RRGGBB or #RGB). Ratios are shown truncated to two
decimals (never rounded up), and the verdict uses the exact value: 4.499:1
fails a 4.5:1 minimum.

Exit status: 0 when every pair meets its minimum (with --adjust: when a
color was found), 1 when a pair fails (or no color meets it), 2 on usage
errors.
"""

import math
import os
import sys

sys.dont_write_bytecode = True  # no __pycache__ next to the scripts in the repository
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from colorspace import contrast_ratio, lab_to_rgb, parse_hex, rgb_to_lab, to_hex  # noqa: E402

MINIMUMS = {"text": 4.5, "large": 3.0, "ui": 3.0}


class UsageError(Exception):
    pass


def fmt_ratio(ratio):
    return f"{math.floor(ratio * 100) / 100:.2f}:1"


def color(text):
    try:
        return parse_hex(text)
    except ValueError as error:
        raise UsageError(str(error)) from None


def kind_minimum(kind):
    if kind not in MINIMUMS:
        raise UsageError(f'unknown kind "{kind}" (expected text, large or ui)')
    return MINIMUMS[kind]


def read_pairs(path, default_kind):
    handle = sys.stdin if path == "-" else open(path, encoding="utf-8")
    pairs = []
    with handle:
        for number, line in enumerate(handle, start=1):
            fields = line.split()
            if not fields or fields[0].startswith("#"):
                continue
            if len(fields) not in (3, 4):
                raise UsageError(f"line {number}: expected LABEL FG BG [KIND]")
            kind = fields[3] if len(fields) == 4 else default_kind
            pairs.append((fields[0], fields[1], fields[2], kind))
    if not pairs:
        raise UsageError("no pairs in the file")
    return pairs


def report(pairs):
    lines = [
        "| Pair | Foreground | Background | Ratio | Minimum | Result |",
        "|---|---|---|---|---|---|",
    ]
    failed = False
    for label, fg_text, bg_text, kind in pairs:
        fg, bg = color(fg_text), color(bg_text)
        minimum = kind_minimum(kind)
        ratio = contrast_ratio(fg, bg)
        passed = ratio >= minimum
        failed |= not passed
        lines.append(
            f"| {label} | {to_hex(fg)} | {to_hex(bg)} | {fmt_ratio(ratio)} "
            f"| {minimum:g}:1 ({kind}) | {'pass' if passed else 'FAIL'} |"
        )
    print("\n".join(lines))
    return 1 if failed else 0


def adjust(rgb, against, minimum):
    """Returns the color nearest in L* to rgb that meets the minimum, or None.

    Searches darker and lighter separately and keeps the smaller change.
    Contrast moves monotonically with L* on each side of the target's
    luminance, so a bisection finds the first L* that passes. Every
    candidate is rounded to 8-bit sRGB before it is tested, so the result
    meets the minimum as written in hex.
    """
    lightness, a, b = rgb_to_lab(rgb)

    def candidate(value):
        return lab_to_rgb((value, a, b))

    def passes(value):
        return contrast_ratio(candidate(value), against) >= minimum

    best = None
    for end in (0.0, 100.0):
        if not passes(end):
            continue
        failing, passing = lightness, end
        for _ in range(60):
            middle = (failing + passing) / 2
            if passes(middle):
                passing = middle
            else:
                failing = middle
        change = abs(passing - lightness)
        if best is None or change < best[0]:
            best = (change, candidate(passing))
    return best


def run_adjust(color_text, against_text, kind):
    rgb, against = color(color_text), color(against_text)
    minimum = kind_minimum(kind)
    original = contrast_ratio(rgb, against)
    header = [
        "| Color | Against | Ratio | Minimum | Adjusted | Adjusted ratio | Change in L* |",
        "|---|---|---|---|---|---|---|",
    ]
    if original >= minimum:
        print("\n".join(header + [
            f"| {to_hex(rgb)} | {to_hex(against)} | {fmt_ratio(original)} "
            f"| {minimum:g}:1 ({kind}) | {to_hex(rgb)} (already meets it) "
            f"| {fmt_ratio(original)} | 0 |"
        ]))
        return 0
    found = adjust(rgb, against, minimum)
    if found is None:
        print(f"contrast: no color with the lightness of {to_hex(rgb)} changed reaches "
              f"{minimum:g}:1 against {to_hex(against)}", file=sys.stderr)
        return 1
    change, adjusted = found
    print("\n".join(header + [
        f"| {to_hex(rgb)} | {to_hex(against)} | {fmt_ratio(original)} "
        f"| {minimum:g}:1 ({kind}) | {to_hex(adjusted)} "
        f"| {fmt_ratio(contrast_ratio(adjusted, against))} | {change:.1f} |"
    ]))
    return 0


def main(argv):
    kind = "text"
    args = list(argv)
    if args[:1] == ["--kind"]:
        if len(args) < 2:
            raise UsageError("--kind needs a value")
        kind = args[1]
        args = args[2:]
    if not args or args[0] in ("-h", "--help"):
        raise UsageError("missing arguments")
    if args[0] == "--pairs":
        if len(args) != 2:
            raise UsageError("--pairs takes one FILE")
        kind_minimum(kind)
        return report(read_pairs(args[1], kind))
    if args[0] == "--adjust":
        if len(args) != 3:
            raise UsageError("--adjust takes COLOR AGAINST")
        return run_adjust(args[1], args[2], kind)
    if len(args) % 2:
        raise UsageError("colors come in pairs: FG BG")
    kind_minimum(kind)
    pairs = [(f"{args[i]} on {args[i + 1]}", args[i], args[i + 1], kind)
             for i in range(0, len(args), 2)]
    return report(pairs)


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except UsageError as error:
        print(f"contrast: {error}", file=sys.stderr)
        print(__doc__.split("\n\n")[1], file=sys.stderr)
        sys.exit(2)
    except OSError as error:
        print(f"contrast: {error.strerror}: {error.filename}", file=sys.stderr)
        sys.exit(2)
