"""Color math shared by the design-references scripts.

sRGB parsing and formatting, WCAG 2.x relative luminance and contrast ratio,
and CIELAB (D65) for color distances and lightness changes. Standard library
only, so the scripts run on the CI image without installing anything.
"""

import re

_HEX = re.compile(r"^#?([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$")

# sRGB (D65) to CIE XYZ, IEC 61966-2-1.
_RGB_TO_XYZ = (
    (0.4124564, 0.3575761, 0.1804375),
    (0.2126729, 0.7151522, 0.0721750),
    (0.0193339, 0.1191920, 0.9503041),
)
_XYZ_TO_RGB = (
    (3.2404542, -1.5371385, -0.4985314),
    (-0.9692660, 1.8760108, 0.0415560),
    (0.0556434, -0.2040259, 1.0572252),
)
_WHITE_D65 = (0.95047, 1.0, 1.08883)


def parse_hex(text):
    """Returns (r, g, b) as 0-255 integers from "#RRGGBB", "RRGGBB" or "#RGB"."""
    match = _HEX.match(text.strip())
    if not match:
        raise ValueError(f'not a hex color: "{text}" (expected #RRGGBB)')
    digits = match.group(1)
    if len(digits) == 3:
        digits = "".join(c * 2 for c in digits)
    return tuple(int(digits[i:i + 2], 16) for i in (0, 2, 4))


def to_hex(rgb):
    return "#{:02X}{:02X}{:02X}".format(*rgb)


def srgb_to_linear(channel):
    """One 0-255 sRGB channel to linear light, 0-1.

    WCAG 2.x writes the threshold as 0.03928, the sRGB standard as 0.04045.
    No 8-bit value lies between them (10/255 = 0.0392, 11/255 = 0.0431), so
    both give the same result here.
    """
    c = channel / 255
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def linear_to_srgb(value):
    """Linear light to an sRGB channel, 0-1, not clamped."""
    if value <= 0.0031308:
        return 12.92 * value
    return 1.055 * value ** (1 / 2.4) - 0.055


def relative_luminance(rgb):
    r, g, b = (srgb_to_linear(c) for c in rgb)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast_ratio(rgb_a, rgb_b):
    la, lb = relative_luminance(rgb_a), relative_luminance(rgb_b)
    lighter, darker = max(la, lb), min(la, lb)
    return (lighter + 0.05) / (darker + 0.05)


def _mul(matrix, vector):
    return tuple(sum(m * v for m, v in zip(row, vector)) for row in matrix)


def _lab_f(t):
    return t ** (1 / 3) if t > (6 / 29) ** 3 else t / (3 * (6 / 29) ** 2) + 4 / 29


def _lab_f_inv(t):
    return t ** 3 if t > 6 / 29 else 3 * (6 / 29) ** 2 * (t - 4 / 29)


def rgb_to_lab(rgb):
    xyz = _mul(_RGB_TO_XYZ, [srgb_to_linear(c) for c in rgb])
    fx, fy, fz = (_lab_f(v / w) for v, w in zip(xyz, _WHITE_D65))
    return (116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz))


def lab_to_rgb(lab):
    """CIELAB to 0-255 sRGB integers, each channel clamped to the gamut."""
    lightness, a, b = lab
    fy = (lightness + 16) / 116
    fx, fz = fy + a / 500, fy - b / 200
    xyz = [_lab_f_inv(f) * w for f, w in zip((fx, fy, fz), _WHITE_D65)]
    rgb = _mul(_XYZ_TO_RGB, xyz)
    return tuple(
        round(min(1.0, max(0.0, linear_to_srgb(max(0.0, v)))) * 255) for v in rgb
    )


def delta_e76(lab_a, lab_b):
    return sum((x - y) ** 2 for x, y in zip(lab_a, lab_b)) ** 0.5
