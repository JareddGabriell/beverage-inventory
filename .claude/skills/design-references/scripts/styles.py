#!/usr/bin/env python3
"""Summarizes a *-styles.json file written by capture-url.mjs, in Markdown.

Usage:
  styles.py [--top N] STYLES.json

Prints the colors (text, backgrounds by painted area, borders, CSS custom
properties), the type styles in use, and the spacing and corner radius
values, each ranked by use. Values are exact computed styles. Colors given
in another space (oklch(), color(), lab()) are listed as written, not
converted.

Conversion to dp: Android browsers draw 1 CSS px as 1 dp when the page sets
`width=device-width`, and text px as sp at the default font scale. The
summary says whether that holds for the capture (the 375px phone capture of
a page with that meta viewport); otherwise the dp values are [approx].

Exit status: 0 on success, 1 when the file cannot be read, 2 on usage errors.
"""

import json
import re
import sys

_HEX = re.compile(r"^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")
_RGB = re.compile(r"^rgba?\(\s*([\d.]+)[,\s]+([\d.]+)[,\s]+([\d.]+)(?:\s*[,/]\s*([\d.]+%?))?\s*\)$")


class UsageError(Exception):
    pass


def parse_color(value):
    """Returns (label, alpha) for a computed color; alpha 0 means transparent."""
    if value is None:
        return None, 0.0
    match = _RGB.match(value.strip())
    if not match:
        return f"{value.strip()} (not converted)", 1.0
    r, g, b = (round(float(match.group(i))) for i in (1, 2, 3))
    alpha_text = match.group(4)
    if alpha_text is None:
        alpha = 1.0
    elif alpha_text.endswith("%"):
        alpha = float(alpha_text[:-1]) / 100
    else:
        alpha = float(alpha_text)
    label = "#{:02X}{:02X}{:02X}".format(r, g, b)
    if 0 < alpha < 1:
        label += f" at {round(alpha * 100)}% opacity"
    return label, alpha


def number(value):
    if value is None:
        return None
    return int(value) if float(value).is_integer() else round(float(value), 2)


def ranked(counter, top):
    return sorted(counter.items(), key=lambda item: (-item[1], str(item[0])))[:top]


def add(counter, key, amount=1):
    counter[key] = counter.get(key, 0) + amount


def summarize(data, top):
    elements = data.get("elements", [])
    meta = data.get("metaViewport") or ""
    exact = data.get("viewport") == "mobile-375" and "width=device-width" in meta.replace(" ", "")
    unit = "px = dp" if exact else "px ~ dp [approx]"

    text_colors, backgrounds, background_area, borders = {}, {}, {}, {}
    type_styles, spacing, radii = {}, {}, {}
    for el in elements:
        if el.get("hasText"):
            label, alpha = parse_color(el.get("color"))
            if alpha > 0:
                add(text_colors, label)
            family = (el.get("fontFamily") or "").split(",")[0].strip().strip("\"'")
            key = (family, number(el.get("fontSize")), str(el.get("fontWeight")),
                   number(el.get("lineHeight")), number(el.get("letterSpacing")),
                   el.get("textTransform") or "none")
            add(type_styles, key)
        label, alpha = parse_color(el.get("backgroundColor"))
        if alpha > 0:
            add(backgrounds, label)
            add(background_area, label, el.get("width", 0) * el.get("height", 0))
        if el.get("borderWidth"):
            label, alpha = parse_color(el.get("borderColor"))
            if alpha > 0:
                add(borders, label)
        for value in (el.get("padding") or []) + (el.get("margin") or []) + (el.get("gap") or []):
            if value is not None and value > 0:
                add(spacing, number(value))
        if el.get("borderRadius"):
            add(radii, number(el["borderRadius"]))

    out = [
        f"Source: {data.get('url')} (final URL {data.get('finalUrl')}, HTTP {data.get('httpStatus')})",
        f"Captured: {data.get('capturedAt')}, viewport {data.get('viewport')} "
        f"({data.get('viewportWidth')}px, device scale {data.get('deviceScaleFactor')}), {data.get('browser')}",
        f"Elements: {len(elements)}{' (truncated by the capture)' if data.get('truncated') else ''}. "
        "Values are exact computed styles.",
        f"Meta viewport: {meta or 'none'}. Conversion: 1 CSS px = 1 dp (sp for text) "
        + ("holds for this capture." if exact else "is [approx] for this capture."),
        "",
        "## Text colors (elements with text)",
        "",
        "| Color | Elements |",
        "|---|---|",
    ]
    out += [f"| {c} | {n} |" for c, n in ranked(text_colors, top)]
    total_area = sum(background_area.values()) or 1
    out += ["", "## Background colors (by painted area; nested elements overlap)", "",
            "| Color | Elements | Area share |", "|---|---|---|"]
    out += [f"| {c} | {backgrounds[c]} | {100 * a / total_area:.1f}% |"
            for c, a in ranked(background_area, top)]
    out += ["", "## Border colors", "", "| Color | Elements |", "|---|---|"]
    out += [f"| {c} | {n} |" for c, n in ranked(borders, top)]
    variables = []
    for name, value in sorted((data.get("cssVariables") or {}).items()):
        value = value.strip()
        if _RGB.match(value):
            variables.append((name, value, parse_color(value)[0]))
        elif _HEX.match(value):
            variables.append((name, value, value.upper()))
    out += ["", "## CSS custom properties with color values", "",
            "| Property | Value | Color |", "|---|---|---|"]
    out += [f"| `{n}` | `{v}` | {c} |" for n, v, c in variables]
    out += ["", "## Type styles (elements with text)", "",
            "Family is the first one declared; the browser may have drawn a fallback "
            "(check the page's @font-face rules and the screenshot).", "",
            f"| Family | Size ({unit.replace('dp', 'sp')}) | Weight | Line height (px) "
            "| Letter spacing (px) | Transform | Elements |",
            "|---|---|---|---|---|---|---|"]
    for (family, size, weight, line, spacing_value, transform), n in ranked(type_styles, top):
        out.append(f"| {family} | {size} | {weight} | {'normal' if line is None else line} "
                   f"| {'normal' if spacing_value is None else spacing_value} | {transform} | {n} |")
    out += ["", f"## Spacing: padding, margin and gap ({unit})", "",
            "| Value | Uses | On the 4dp grid |", "|---|---|---|"]
    out += [f"| {v} | {n} | {'yes' if float(v) % 4 == 0 else 'no'} |" for v, n in ranked(spacing, top)]
    out += ["", f"## Corner radius ({unit})", "", "| Value | Elements |", "|---|---|"]
    out += [f"| {v} | {n} |" for v, n in ranked(radii, top)]
    return "\n".join(out)


def main(argv):
    args = list(argv)
    top = 12
    if args[:1] == ["--top"]:
        if len(args) < 2 or not args[1].isdigit() or int(args[1]) < 1:
            raise UsageError("--top needs a number of at least 1")
        top = int(args[1])
        args = args[2:]
    if len(args) != 1 or args[0].startswith("-"):
        raise UsageError("expected one STYLES.json")
    try:
        with open(args[0], encoding="utf-8") as handle:
            data = json.load(handle)
    except OSError as error:
        print(f"styles: {error.strerror}: {args[0]}", file=sys.stderr)
        return 1
    except json.JSONDecodeError as error:
        print(f"styles: not a styles file ({error.msg})", file=sys.stderr)
        return 1
    if not isinstance(data, dict) or not isinstance(data.get("elements"), list):
        print("styles: not a styles file (no elements list)", file=sys.stderr)
        return 1
    print(summarize(data, top))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except UsageError as error:
        print(f"styles: {error}", file=sys.stderr)
        print(__doc__.split("\n\n")[1], file=sys.stderr)
        sys.exit(2)
