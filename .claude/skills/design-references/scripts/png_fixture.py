#!/usr/bin/env python3
"""Test helper: writes small PNG files for palette.test.sh.

Not used by the skill itself. It builds images from flat rectangles, so the
expected palette is known, and exercises the decoder paths of palette.py:
every row filter, every 8-bit color type, embedded ICC descriptions, and the
inputs palette.py must reject.

Usage:
  png_fixture.py OUT.png WIDTH HEIGHT FILL [options]

Options:
  --rect X,Y,W,H,HEX     paint a rectangle (repeatable, painted in order)
  --alpha X,Y,W,H,A      set the alpha of a rectangle (color types 4 and 6)
  --noise HEX,HEX,...    paint every pixel with one of these colors, picked by a
                         fixed pseudo-random sequence (hits every filter branch)
  --color-type N         0 gray, 2 RGB (default), 3 palette, 4 gray+alpha, 6 RGBA
  --filters LIST         row filters to cycle through, for example 0,1,2,3,4
  --icc-desc TEXT        embed an ICC profile whose description is TEXT
  --icc-tag desc|mluc    ICC description tag type (default mluc, as in ICC v4)
  --depth N              bit depth written in the header (only 8 is encoded)
  --interlace            set the interlace flag in the header
"""

import struct
import sys
import zlib


def chunk(kind, body):
    return (struct.pack(">I", len(body)) + kind + body
            + struct.pack(">I", zlib.crc32(kind + body) & 0xFFFFFFFF))


def icc_profile(description, tag_type):
    if tag_type == "desc":
        text = description.encode("latin-1") + b"\x00"
        tag = b"desc" + b"\x00" * 4 + struct.pack(">I", len(text)) + text
    else:
        text = description.encode("utf-16-be")
        tag = (b"mluc" + b"\x00" * 4 + struct.pack(">II", 1, 12)
               + b"enUS" + struct.pack(">II", len(text), 28) + text)
    offset = 128 + 4 + 12
    header = struct.pack(">I", offset + len(tag)) + b"\x00" * 124
    return header + struct.pack(">I", 1) + struct.pack(">4sII", b"desc", offset, len(tag)) + tag


def paeth(a, b, c):
    p = a + b - c
    pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
    if pa <= pb and pa <= pc:
        return a
    return b if pb <= pc else c


def filter_row(kind, row, previous, bpp):
    out = bytearray([kind])
    for i, value in enumerate(row):
        left = row[i - bpp] if i >= bpp else 0
        up = previous[i]
        upper_left = previous[i - bpp] if i >= bpp else 0
        predictor = (0, left, up, (left + up) >> 1, paeth(left, up, upper_left))[kind]
        out.append((value - predictor) & 0xFF)
    return out


def main(argv):
    out, width, height, fill = argv[0], int(argv[1]), int(argv[2]), argv[3]
    rects, alphas, filters, noise = [], [], [0], []
    color_type, depth, interlace, icc_desc, icc_tag = 2, 8, 0, None, "mluc"
    args = argv[4:]
    while args:
        option = args.pop(0)
        if option == "--rect":
            rects.append(args.pop(0).split(","))
        elif option == "--alpha":
            alphas.append([int(v) for v in args.pop(0).split(",")])
        elif option == "--noise":
            noise = args.pop(0).split(",")
        elif option == "--color-type":
            color_type = int(args.pop(0))
        elif option == "--filters":
            filters = [int(v) for v in args.pop(0).split(",")]
        elif option == "--icc-desc":
            icc_desc = args.pop(0)
        elif option == "--icc-tag":
            icc_tag = args.pop(0)
        elif option == "--depth":
            depth = int(args.pop(0))
        elif option == "--interlace":
            interlace = 1
        else:
            raise SystemExit(f"png_fixture: unknown option {option}")

    def rgb(text):
        return tuple(int(text.lstrip("#")[i:i + 2], 16) for i in (0, 2, 4))

    pixels = [[rgb(fill) + (255,) for _ in range(width)] for _ in range(height)]
    state = 12345
    for row in pixels if noise else []:
        for x in range(width):
            state = (1103515245 * state + 12345) % 2 ** 31
            row[x] = rgb(noise[(state >> 16) % len(noise)]) + (255,)
    for x, y, w, h, color in rects:
        for yy in range(int(y), int(y) + int(h)):
            for xx in range(int(x), int(x) + int(w)):
                pixels[yy][xx] = rgb(color) + (255,)
    for x, y, w, h, a in alphas:
        for yy in range(y, y + h):
            for xx in range(x, x + w):
                pixels[yy][xx] = pixels[yy][xx][:3] + (a,)

    palette = []
    if color_type == 3:
        for row in pixels:
            for p in row:
                if p[:3] not in palette:
                    palette.append(p[:3])

    def encode(p):
        if color_type == 0:
            return bytes([p[0]])
        if color_type == 2:
            return bytes(p[:3])
        if color_type == 3:
            return bytes([palette.index(p[:3])])
        if color_type == 4:
            return bytes([p[0], p[3]])
        return bytes(p)

    bpp = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[color_type]
    raw = bytearray()
    previous = bytearray(width * bpp)
    for y, row in enumerate(pixels):
        line = bytearray(b"".join(encode(p) for p in row))
        raw += filter_row(filters[y % len(filters)], line, previous, bpp)
        previous = line

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, depth, color_type, 0, 0, interlace))
    if icc_desc is not None:
        png += chunk(b"iCCP", b"Profile\x00\x00" + zlib.compress(icc_profile(icc_desc, icc_tag)))
    if color_type == 3:
        png += chunk(b"PLTE", b"".join(bytes(c) for c in palette))
    png += chunk(b"IDAT", zlib.compress(bytes(raw)))
    png += chunk(b"IEND", b"")
    with open(out, "wb") as handle:
        handle.write(png)


if __name__ == "__main__":
    main(sys.argv[1:])
