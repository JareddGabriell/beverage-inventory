#!/usr/bin/env python3
"""Samples the colors of a PNG screenshot and groups them into a palette.

Usage:
  palette.py [options] IMAGE.png

Options:
  --region X,Y,W,H   sample only this rectangle, in image pixels
  --colors N         at most N colors in the table (default 12)
  --threshold DE     merge colors within this CIE76 distance (default 2)
  --min-share PCT    hide colors below PCT percent of the pixels (default 0.1)
  --step N           read one pixel in N along each axis (default 1)
  --format md|json   output format (default md)

How it groups: every exact color is counted. In order of frequency, a color
joins the first group whose representative is within the threshold; a color
that matches no group and holds at least 0.01% of the pixels starts a new
group; the rest (anti-aliasing and gradient pixels) is counted as "other".
The representative, and so the hex shown, is the most frequent exact color
of the group: a value that is really in the image.

Input: PNG only, 8 bits per channel, not interlaced. Convert other formats
first (for example `magick in.webp -depth 8 out.png`); a lossy original stays lossy,
so record it in the reference file. Pixels that are not fully opaque are
skipped and counted.

Color profiles: an embedded ICC profile named "Display P3" (iPhone
screenshots) is converted to sRGB. sRGB-tagged and untagged images are read
as sRGB. Any other embedded profile is read as sRGB and reported, so its
values must be marked [approx].

Exit status: 0 on success, 1 when the image cannot be read, 2 on usage errors.
"""

import json
import os
import struct
import sys
import zlib

sys.dont_write_bytecode = True  # no __pycache__ next to the scripts in the repository
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from colorspace import delta_e76, linear_to_srgb, rgb_to_lab, srgb_to_linear, to_hex  # noqa: E402

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
CHANNELS = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}
SEED_SHARE = 0.0001


class UsageError(Exception):
    pass


class ImageError(Exception):
    pass


# ---------- PNG decoding ----------

def _unfilter(data, width, height, bpp):
    """Undoes the PNG row filters. Returns the raw scanlines as one bytearray."""
    stride = width * bpp
    out = bytearray(stride * height)
    previous = bytearray(stride)
    position = 0
    mask_low = int.from_bytes(b"\x7f" * stride, "big")
    mask_high = int.from_bytes(b"\x80" * stride, "big")
    for y in range(height):
        if position >= len(data):
            raise ImageError("image data ends early")
        kind = data[position]
        row = bytearray(data[position + 1:position + 1 + stride])
        position += 1 + stride
        if len(row) != stride:
            raise ImageError("image data ends early")
        if kind == 0:
            pass
        elif kind == 2:
            # Bytewise addition without carries between bytes, on the whole row.
            a = int.from_bytes(row, "big")
            b = int.from_bytes(previous, "big")
            total = ((a & mask_low) + (b & mask_low)) ^ ((a ^ b) & mask_high)
            row = bytearray(total.to_bytes(stride, "big"))
        elif kind == 1:
            for i in range(bpp, stride):
                row[i] = (row[i] + row[i - bpp]) & 0xFF
        elif kind == 3:
            for i in range(stride):
                left = row[i - bpp] if i >= bpp else 0
                row[i] = (row[i] + ((left + previous[i]) >> 1)) & 0xFF
        elif kind == 4:
            for i in range(stride):
                if i >= bpp:
                    left, upper_left = row[i - bpp], previous[i - bpp]
                else:
                    left = upper_left = 0
                up = previous[i]
                p = left + up - upper_left
                pa, pb, pc = abs(p - left), abs(p - up), abs(p - upper_left)
                if pa <= pb and pa <= pc:
                    predictor = left
                elif pb <= pc:
                    predictor = up
                else:
                    predictor = upper_left
                row[i] = (row[i] + predictor) & 0xFF
        else:
            raise ImageError(f"unknown PNG filter type {kind} in row {y}")
        out[y * stride:(y + 1) * stride] = row
        previous = row
    return out


def _icc_description(profile):
    """The 'desc' tag of an ICC profile (v2 'desc' or v4 'mluc'), or None."""
    try:
        (count,) = struct.unpack(">I", profile[128:132])
        for i in range(count):
            signature, offset, size = struct.unpack(">4sII", profile[132 + 12 * i:144 + 12 * i])
            if signature != b"desc":
                continue
            tag = profile[offset:offset + size]
            if tag[:4] == b"desc":
                (length,) = struct.unpack(">I", tag[8:12])
                return tag[12:12 + length].rstrip(b"\x00").decode("latin-1")
            if tag[:4] == b"mluc":
                record_size = struct.unpack(">I", tag[12:16])[0]
                if record_size < 12:
                    return None
                length, text_offset = struct.unpack(">II", tag[20:28])
                return tag[text_offset:text_offset + length].decode("utf-16-be")
    except (struct.error, UnicodeDecodeError):
        return None
    return None


def read_png(path):
    """Returns (width, height, rgba bytearray, profile name or None, sRGB chunk present)."""
    with open(path, "rb") as handle:
        blob = handle.read()
    if not blob.startswith(PNG_SIGNATURE):
        raise ImageError("not a PNG file; convert it first, for example `magick in.webp -depth 8 out.png`")
    position = len(PNG_SIGNATURE)
    header = None
    palette = None
    transparency = None
    profile_name = None
    srgb = False
    idat = []
    while position + 8 <= len(blob):
        length, kind = struct.unpack(">I4s", blob[position:position + 8])
        body = blob[position + 8:position + 8 + length]
        position += 12 + length
        if kind == b"IHDR":
            header = struct.unpack(">IIBBBBB", body)
        elif kind == b"PLTE":
            palette = body
        elif kind == b"tRNS":
            transparency = body
        elif kind == b"iCCP":
            name, _, rest = body.partition(b"\x00")
            try:
                description = _icc_description(zlib.decompress(rest[1:]))
            except zlib.error:
                description = None
            profile_name = description or name.decode("latin-1")
        elif kind == b"sRGB":
            srgb = True
        elif kind == b"IDAT":
            idat.append(body)
        elif kind == b"IEND":
            break
    if header is None:
        raise ImageError("PNG without an IHDR chunk")
    width, height, depth, color_type, _, _, interlace = header
    if color_type not in CHANNELS:
        raise ImageError(f"unsupported PNG color type {color_type}")
    if depth != 8:
        raise ImageError(f"{depth}-bit PNG; convert it to 8 bits per channel first "
                         "(for example `magick in.png -depth 8 out.png`)")
    if interlace:
        raise ImageError("interlaced PNG; save it without interlacing first "
                         "(for example `magick in.png -interlace none out.png`)")
    if color_type == 3 and palette is None:
        raise ImageError("palette PNG without a PLTE chunk")
    try:
        data = zlib.decompress(b"".join(idat))
    except zlib.error as error:
        raise ImageError(f"corrupt image data ({error})") from None
    channels = CHANNELS[color_type]
    raw = _unfilter(data, width, height, channels)
    return width, height, _to_rgba(raw, color_type, palette, transparency), profile_name, srgb


def _to_rgba(raw, color_type, palette, transparency):
    if color_type == 6:
        return raw
    pixels = len(raw) // CHANNELS[color_type]
    out = bytearray(pixels * 4)
    if color_type == 2:
        out[0::4], out[1::4], out[2::4] = raw[0::3], raw[1::3], raw[2::3]
        out[3::4] = b"\xff" * pixels
    elif color_type == 0:
        out[0::4] = out[1::4] = out[2::4] = raw
        out[3::4] = b"\xff" * pixels
    elif color_type == 4:
        out[0::4] = out[1::4] = out[2::4] = raw[0::2]
        out[3::4] = raw[1::2]
    else:
        alphas = bytes(transparency or b"") + b"\xff" * 256
        if max(raw, default=0) * 3 + 3 > len(palette):
            raise ImageError("palette index outside the PLTE chunk")
        for i, index in enumerate(raw):
            out[4 * i:4 * i + 3] = palette[3 * index:3 * index + 3]
            out[4 * i + 3] = alphas[index]
    return out


# ---------- Display P3 to sRGB ----------

def _xyz_matrix(primaries, white):
    """RGB to XYZ matrix from xy chromaticities of the primaries and white."""
    columns = [(x / y, 1.0, (1 - x - y) / y) for x, y in primaries]
    wx, wy = white
    target = (wx / wy, 1.0, (1 - wx - wy) / wy)
    scales = _solve3([[columns[c][r] for c in range(3)] for r in range(3)], target)
    return [[columns[c][r] * scales[c] for c in range(3)] for r in range(3)]


def _solve3(m, v):
    det = _det3(m)
    result = []
    for c in range(3):
        replaced = [[v[r] if k == c else m[r][k] for k in range(3)] for r in range(3)]
        result.append(_det3(replaced) / det)
    return result


def _det3(m):
    return (m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1])
            - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0])
            + m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0]))


def _inverse3(m):
    det = _det3(m)
    cof = [[(m[(r + 1) % 3][(c + 1) % 3] * m[(r + 2) % 3][(c + 2) % 3]
             - m[(r + 1) % 3][(c + 2) % 3] * m[(r + 2) % 3][(c + 1) % 3]) for r in range(3)]
           for c in range(3)]
    return [[cof[r][c] / det for c in range(3)] for r in range(3)]


def _p3_to_srgb_matrix():
    d65 = (0.3127, 0.3290)
    p3 = _xyz_matrix([(0.680, 0.320), (0.265, 0.690), (0.150, 0.060)], d65)
    srgb = _xyz_matrix([(0.640, 0.330), (0.300, 0.600), (0.150, 0.060)], d65)
    inverse = _inverse3(srgb)
    return [[sum(inverse[r][k] * p3[k][c] for k in range(3)) for c in range(3)] for r in range(3)]


P3_TO_SRGB = _p3_to_srgb_matrix()


def p3_to_srgb(rgb):
    """Display P3 (same transfer curve as sRGB) to 8-bit sRGB, clipped to the gamut."""
    linear = [srgb_to_linear(c) for c in rgb]
    out = []
    for row in P3_TO_SRGB:
        value = sum(m * v for m, v in zip(row, linear))
        out.append(round(min(1.0, max(0.0, linear_to_srgb(max(0.0, value)))) * 255))
    return tuple(out)


# ---------- Palette ----------

def count_colors(width, height, rgba, region, step):
    x0, y0, w, h = region
    counts = {}
    skipped = 0
    for y in range(y0, y0 + h, step):
        base = y * width * 4
        for x in range(x0, x0 + w, step):
            i = base + 4 * x
            if rgba[i + 3] != 255:
                skipped += 1
                continue
            key = (rgba[i], rgba[i + 1], rgba[i + 2])
            counts[key] = counts.get(key, 0) + 1
    return counts, skipped


def group_colors(counts, threshold):
    """Greedy grouping by frequency. Returns (groups, other pixel count)."""
    total = sum(counts.values())
    ordered = sorted(counts.items(), key=lambda item: (-item[1], item[0]))
    groups = []  # [representative rgb, lab, pixels, members]
    other = 0
    for rgb, pixels in ordered:
        if not groups and pixels / total < SEED_SHARE:
            other = total  # no group can start any more, so nothing can merge
            break
        lab = rgb_to_lab(rgb)
        for group in groups:
            if delta_e76(lab, group[1]) <= threshold:
                group[2] += pixels
                group[3] += 1
                break
        else:
            if pixels / total >= SEED_SHARE:
                groups.append([rgb, lab, pixels, 1])
            else:
                other += pixels
    groups.sort(key=lambda group: (-group[2], group[0]))
    return groups, other


def parse_args(argv):
    options = {"region": None, "colors": 12, "threshold": 2.0, "min_share": 0.1,
               "step": 1, "format": "md"}
    names = {"--region": "region", "--colors": "colors", "--threshold": "threshold",
             "--min-share": "min_share", "--step": "step", "--format": "format"}
    image = None
    args = list(argv)
    while args:
        arg = args.pop(0)
        if arg in names:
            if not args:
                raise UsageError(f"{arg} needs a value")
            options[names[arg]] = args.pop(0)
        elif arg.startswith("-"):
            raise UsageError(f"unknown option {arg}")
        elif image is None:
            image = arg
        else:
            raise UsageError("only one image at a time")
    if image is None:
        raise UsageError("missing IMAGE")
    try:
        options["colors"] = int(options["colors"])
        options["threshold"] = float(options["threshold"])
        options["min_share"] = float(options["min_share"])
        options["step"] = int(options["step"])
        if options["region"] is not None:
            options["region"] = tuple(int(v) for v in options["region"].split(","))
    except ValueError:
        raise UsageError("numeric option with a non-numeric value") from None
    if options["region"] is not None and (len(options["region"]) != 4
                                          or min(options["region"]) < 0
                                          or 0 in options["region"][2:]):
        raise UsageError("--region is X,Y,W,H with W and H above zero")
    if options["colors"] < 1 or options["step"] < 1 or options["threshold"] < 0:
        raise UsageError("--colors and --step must be at least 1, --threshold at least 0")
    if options["format"] not in ("md", "json"):
        raise UsageError("--format is md or json")
    return image, options


def main(argv):
    image, options = parse_args(argv)
    try:
        width, height, rgba, profile, srgb_chunk = read_png(image)
    except OSError as error:
        raise ImageError(f"{error.strerror}: {image}") from None
    region = options["region"] or (0, 0, width, height)
    x0, y0, w, h = region
    if x0 + w > width or y0 + h > height:
        raise UsageError(f"--region {x0},{y0},{w},{h} is outside the {width}x{height} image")

    counts, skipped = count_colors(width, height, rgba, region, options["step"])
    if not counts:
        raise ImageError("no opaque pixels in the sampled area")
    converted = profile is not None and "display p3" in profile.lower()
    if converted:
        merged = {}
        for rgb, pixels in counts.items():
            key = p3_to_srgb(rgb)
            merged[key] = merged.get(key, 0) + pixels
        counts = merged
    if converted:
        handling = f"{profile}, converted to sRGB"
    elif profile is not None and "srgb" not in profile.lower():
        handling = f"{profile}, NOT converted: read as sRGB, mark the values [approx]"
    elif profile is not None or srgb_chunk:
        handling = "sRGB"
    else:
        handling = "untagged, read as sRGB"

    total = sum(counts.values())
    groups, other = group_colors(counts, options["threshold"])
    shown = [g for g in groups if 100 * g[2] / total >= options["min_share"]][:options["colors"]]
    hidden = total - other - sum(g[2] for g in shown)

    if options["format"] == "json":
        print(json.dumps({
            "image": os.path.basename(image), "width": width, "height": height,
            "region": list(region), "step": options["step"], "profile": handling,
            "pixels": total, "skipped_not_opaque": skipped,
            "threshold_delta_e76": options["threshold"], "values": "sampled",
            "colors": [{"hex": to_hex(g[0]), "share": round(100 * g[2] / total, 2),
                        "pixels": g[2], "merged": g[3]} for g in shown],
            "other_share": round(100 * (other + hidden) / total, 2),
        }, indent=2))
        return 0

    area = "whole image" if options["region"] is None else "region {},{},{},{}".format(*region)
    lines = [
        f"Image: {os.path.basename(image)} ({width}x{height} px), {area}, step {options['step']}",
        f"Color profile: {handling}",
        f"Pixels sampled: {total}; skipped (not opaque): {skipped}",
        f"Values are sampled from pixels. Colors within CIE76 {options['threshold']:g} are merged.",
        "",
        "| # | Hex | Share | Colors merged |",
        "|---|---|---|---|",
    ]
    for number, group in enumerate(shown, start=1):
        lines.append(f"| {number} | {to_hex(group[0])} | {100 * group[2] / total:.1f}% | {group[3]} |")
    lines.append(f"| | other | {100 * (other + hidden) / total:.1f}% | |")
    print("\n".join(lines))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except UsageError as error:
        print(f"palette: {error}", file=sys.stderr)
        print(__doc__.split("\n\n")[1], file=sys.stderr)
        sys.exit(2)
    except ImageError as error:
        print(f"palette: {error}", file=sys.stderr)
        sys.exit(1)
