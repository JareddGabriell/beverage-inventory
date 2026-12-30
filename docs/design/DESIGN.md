# Design

Brand values for the Android app. The `material3-compose` skill reads this
file; everything not set here keeps the Material 3 default.

This file decides values. Issue #38 applied them to `Color.kt`, `Theme.kt`,
`Type.kt` and the `app_name` string; change a value here first, then in the
code. `ThemeColorsTest` holds the color table below and `ThemeContrastTest`
checks the contrast pairs on the real theme.

## Sources

| Reference file | Type | Used for |
|---|---|---|
| `references/restaurante.md` | `client-brand` | Brand green (#0D4B34), lighter green (#4BA48C), accent green (#00703F), Montserrat |
| `references/linear.md` | `third-party` | Observations only: one centered column per form step, outlined fields with a placeholder, button sizes. No color, logo, name or text of it is used |

## Decisions

### Decided

All decided by the human in the session on 2026-12-07, after approving the
reference files (issue #36).

| Decision | Value | Decided by, where |
|---|---|---|
| App name | Estoque Pantanal (user-facing, `app_name`) | The human, issue #36, 2026-12-07 |
| Dynamic color | Off: the app always uses the brand scheme below, never the wallpaper colors | The human, issue #36, 2026-12-07 |
| Theme mode | A setting with three options: Sistema, Claro, Escuro (pt-BR labels). The default follows the device | The human, issue #36, 2026-12-07 |
| Brand color | `primary` #0D4B34 in light mode, the restaurant header green (`references/restaurante.md`, palette, exact) | The human, issue #36, 2026-12-07 |
| Light scheme values given by the human | `primary`, `onPrimary`, `background`, `surface`, the five `surfaceContainer*` roles, `onSurface`, `onSurfaceVariant`, `outline` (table below) | The human, issue #36, 2026-12-07 |
| Dark scheme values given by the human | `primary`, `onPrimary`, `background`, `surface`, four `surfaceContainer*` roles, `onSurface`, `onSurfaceVariant`, `outline`, `outlineVariant` (table below) | The human, issue #36, 2026-12-07 |
| Lighter green #4BA48C | Never with white text (3.00:1). Only as a container with #00261A text (5.40:1) | The human, issue #36, 2026-12-07 |
| Secondary roles, light | `secondaryContainer` #4BA48C with `onSecondaryContainer` #00261A; `secondary` #206F59 with `onSecondary` #FFFFFF. The dark secondary roles stay as derived | The human, PR #37, 2026-12-07 |
| Placeholder text | `onSurfaceVariant`, not the lighter gray seen in `references/linear.md` (2.67:1) | The human, issue #36, 2026-12-07 |
| Typeface | Montserrat (SIL Open Font License), bundled in the APK. TuskerGrotesk is left out because of its license | The human, issue #36, 2026-12-07 |
| Font weights | 400, 500 and 600, from the variable font of `google/fonts` (the only form it ships) | The human, issue #38, 2026-12-07 |
| Fixed roles | The 12 `*Fixed` roles of material3 1.5.0 are derived with the M3 tone rule (below), the same in both schemes | The human, issue #38, 2026-12-07 |
| Type scale | M3 type scale; titles in sentence case, never uppercase | The human, issue #36, 2026-12-07 |
| Spacing | 4dp grid | The human, issue #36, 2026-12-07 |
| Buttons | 48dp tall with 4dp corners (`extraSmall`), as in `references/linear.md`, on every button (option a of the open question). Applied in `ui/theme/Buttons.kt`, because material3 buttons do not read their shape from the theme's `Shapes`; `ThemeButtonsTest` checks it | The human, issue #53, 2026-12-23 |
| "Enviar no WhatsApp" button | The brand `primary`, as every main action, with text only: neither the green #25D366 nor the icon of WhatsApp | The human, issue #67, 2026-12-28 |

### Open

- [ ] Logo and launcher icon: waiting for the SVG from the restaurant.
- [ ] Tabular figures for counts. Options: (a) turn on Montserrat's
      tabular figures (`fontFeatureSettings = "tnum"`) for count and
      quantity text, so columns of numbers line up; (b) proportional
      figures everywhere. The bundled font file includes the `tnum`
      feature (checked in #38).
- [ ] Review the roles marked `derived` in the table below (origin column).
- [ ] The four dark container values were mapped to `surfaceContainerLow`,
      `surfaceContainer`, `surfaceContainerHigh` and
      `surfaceContainerHighest`, and `surfaceContainerLowest` was derived;
      confirm.
- [ ] `tertiary` uses the site's accent green #00703F, close in hue to
      `primary`. Options: (a) keep it; (b) a hue further away, as M3
      generated schemes do.

## Color roles

Origin:

- **decided**: a value the human gave (Decided table above).
- **derived**: not given by the human; for review. Derived values use the
  tone rule of the human's own values, which all sit on M3 tones (CIELAB
  L* of 10, 20, 30, 50, 80, 90 and so on): the role's M3 tone as L*, with
  the hue and chroma of the given colors of the same family. Computed with
  `.claude/skills/design-references/scripts/colorspace.py` (CIELAB LCh,
  D65). No scheme generator was used.

Derivation inputs: primary family hue 166 (mean of #0D4B34, #94D1BA,
#00382A and #00261A), chroma 18 to 25; secondary family hue 172 (#4BA48C),
chroma 12 to 14 (dark scheme only); tertiary family hue 154 (#00703F), chroma 20 to 30;
neutral hue 155, chroma 1 to 2.

| Role | Light | Dark | Origin |
|---|---|---|---|
| primary | #0D4B34 | #94D1BA | decided |
| onPrimary | #FFFFFF | #00382A | decided |
| primaryContainer | #B3EFD6 | #1E4F3E | derived: tone 90 and 30, primary hue |
| onPrimaryContainer | #002115 | #B3EFD6 | derived: tone 10 and 90, primary hue |
| secondary | #206F59 | #ABCEC2 | light: decided; dark: derived, tone 80, secondary hue |
| onSecondary | #FFFFFF | #1C352E | light: decided; dark: derived, tone 20 |
| secondaryContainer | #4BA48C | #324C44 | light: decided (`references/restaurante.md`, exact); dark: derived, tone 30, secondary hue |
| onSecondaryContainer | #00261A | #CBE9DF | light: decided; dark: derived, tone 90 |
| tertiary | #00703F | #98D4AD | light: derived from `references/restaurante.md` (accent green, exact); dark: derived, tone 80 |
| onTertiary | #FFFFFF | #0C3820 | derived: white on the site accent; dark tone 20 |
| tertiaryContainer | #B4F0C8 | #175131 | derived: tone 90 and 30, tertiary hue |
| onTertiaryContainer | #00210E | #B4F0C8 | derived: tone 10 and 90 |
| error | #BA1A1A | #FFB4AB | derived: M3 baseline error palette |
| onError | #FFFFFF | #690005 | derived: M3 baseline |
| errorContainer | #FFDAD6 | #93000A | derived: M3 baseline |
| onErrorContainer | #410002 | #FFDAD6 | derived: M3 baseline |
| background | #F7FAF8 | #121413 | decided |
| onBackground | #191C1A | #E2E3E0 | derived: equal to `onSurface`, as in M3 |
| surface | #F7FAF8 | #121413 | decided |
| onSurface | #191C1A | #E2E3E0 | decided |
| surfaceVariant | #DFE3E0 | #333634 | derived: equal to `surfaceContainerHighest` |
| onSurfaceVariant | #414944 | #C2C8C2 | decided (also the placeholder color) |
| surfaceTint | #0D4B34 | #94D1BA | derived: equal to `primary`, as in M3 |
| surfaceContainerLowest | #FFFFFF | #0D0F0D | light: decided; dark: derived, tone 4 |
| surfaceContainerLow | #F1F4F2 | #1A1C1B | decided |
| surfaceContainer | #EBEFEC | #1E201F | decided |
| surfaceContainerHigh | #E5E9E6 | #282B29 | decided |
| surfaceContainerHighest | #DFE3E0 | #333634 | decided |
| surfaceDim | #D7DBD8 | #121413 | derived: light tone 87; dark equal to `surface` (tone 6) |
| surfaceBright | #F7FAF8 | #373A38 | derived: light equal to `surface` (tone 98); dark tone 24 |
| inverseSurface | #2E312F | #E2E3E0 | derived: light tone 20; dark equal to the dark `onSurface` |
| inverseOnSurface | #EEF1EF | #2E312F | derived: light tone 95; dark tone 20 |
| inversePrimary | #94D1BA | #0D4B34 | derived: each is the other scheme's `primary` |
| outline | #717973 | #8C928D | decided |
| outlineVariant | #C2C8C2 | #424845 | light: derived, tone 80 (equal to the dark `onSurfaceVariant`); dark: decided |
| scrim | #000000 | #000000 | derived: M3 default |
| primaryFixed | #B3EFD6 | #B3EFD6 | derived: tone 90, equal to the light `primaryContainer` |
| primaryFixedDim | #94D1BA | #94D1BA | derived: tone 80, equal to the dark `primary` |
| onPrimaryFixed | #002115 | #002115 | derived: tone 10, equal to the light `onPrimaryContainer` |
| onPrimaryFixedVariant | #1E4F3E | #1E4F3E | derived: tone 30, equal to the dark `primaryContainer` |
| secondaryFixed | #CBE9DF | #CBE9DF | derived: tone 90, equal to the dark `onSecondaryContainer` |
| secondaryFixedDim | #ABCEC2 | #ABCEC2 | derived: tone 80, equal to the dark `secondary` |
| onSecondaryFixed | #062019 | #062019 | derived: tone 10, secondary hue 172, chroma 12 |
| onSecondaryFixedVariant | #324C44 | #324C44 | derived: tone 30, equal to the dark `secondaryContainer` |
| tertiaryFixed | #B4F0C8 | #B4F0C8 | derived: tone 90, equal to the light `tertiaryContainer` |
| tertiaryFixedDim | #98D4AD | #98D4AD | derived: tone 80, equal to the dark `tertiary` |
| onTertiaryFixed | #00210E | #00210E | derived: tone 10, equal to the light `onTertiaryContainer` |
| onTertiaryFixedVariant | #175131 | #175131 | derived: tone 30, equal to the dark `tertiaryContainer` |

## Contrast

Generated with `contrast.py --pairs`, one file per scheme, with the
template's pairs plus two for fields on `surfaceContainerLowest`
(placeholder and border), and the accent pairs below.

`outlineVariant` is for decorative dividers and has no minimum.

### Fixed roles

The fixed roles are the same in both schemes. Each `onXFixed` and
`onXFixedVariant` on `xFixed` and on `xFixedDim` (`contrast.py --pairs`,
added in #38):

| Pair | Foreground | Background | Ratio | Minimum | Result |
|---|---|---|---|---|---|
| onPrimaryFixed/primaryFixed | #002115 | #B3EFD6 | 13.21:1 | 4.5:1 (text) | pass |
| onPrimaryFixed/primaryFixedDim | #002115 | #94D1BA | 9.84:1 | 4.5:1 (text) | pass |
| onPrimaryFixedVariant/primaryFixed | #1E4F3E | #B3EFD6 | 7.23:1 | 4.5:1 (text) | pass |
| onPrimaryFixedVariant/primaryFixedDim | #1E4F3E | #94D1BA | 5.38:1 | 4.5:1 (text) | pass |
| onSecondaryFixed/secondaryFixed | #062019 | #CBE9DF | 13.23:1 | 4.5:1 (text) | pass |
| onSecondaryFixed/secondaryFixedDim | #062019 | #ABCEC2 | 10.04:1 | 4.5:1 (text) | pass |
| onSecondaryFixedVariant/secondaryFixed | #324C44 | #CBE9DF | 7.21:1 | 4.5:1 (text) | pass |
| onSecondaryFixedVariant/secondaryFixedDim | #324C44 | #ABCEC2 | 5.47:1 | 4.5:1 (text) | pass |
| onTertiaryFixed/tertiaryFixed | #00210E | #B4F0C8 | 13.26:1 | 4.5:1 (text) | pass |
| onTertiaryFixed/tertiaryFixedDim | #00210E | #98D4AD | 10.09:1 | 4.5:1 (text) | pass |
| onTertiaryFixedVariant/tertiaryFixed | #175131 | #B4F0C8 | 7.19:1 | 4.5:1 (text) | pass |
| onTertiaryFixedVariant/tertiaryFixedDim | #175131 | #98D4AD | 5.47:1 | 4.5:1 (text) | pass |

### Light

| Pair | Foreground | Background | Ratio | Minimum | Result |
|---|---|---|---|---|---|
| onPrimary/primary | #FFFFFF | #0D4B34 | 10.12:1 | 4.5:1 (text) | pass |
| onPrimaryContainer/primaryContainer | #002115 | #B3EFD6 | 13.21:1 | 4.5:1 (text) | pass |
| onSecondary/secondary | #FFFFFF | #206F59 | 6.03:1 | 4.5:1 (text) | pass |
| onSecondaryContainer/secondaryContainer | #00261A | #4BA48C | 5.40:1 | 4.5:1 (text) | pass |
| onTertiary/tertiary | #FFFFFF | #00703F | 6.19:1 | 4.5:1 (text) | pass |
| onTertiaryContainer/tertiaryContainer | #00210E | #B4F0C8 | 13.26:1 | 4.5:1 (text) | pass |
| onError/error | #FFFFFF | #BA1A1A | 6.46:1 | 4.5:1 (text) | pass |
| onErrorContainer/errorContainer | #410002 | #FFDAD6 | 13.25:1 | 4.5:1 (text) | pass |
| onBackground/background | #191C1A | #F7FAF8 | 16.34:1 | 4.5:1 (text) | pass |
| onSurface/surface | #191C1A | #F7FAF8 | 16.34:1 | 4.5:1 (text) | pass |
| onSurfaceVariant/surface | #414944 | #F7FAF8 | 8.83:1 | 4.5:1 (text) | pass |
| onSurface/surfaceContainerLowest | #191C1A | #FFFFFF | 17.17:1 | 4.5:1 (text) | pass |
| onSurface/surfaceContainerLow | #191C1A | #F1F4F2 | 15.51:1 | 4.5:1 (text) | pass |
| onSurface/surfaceContainer | #191C1A | #EBEFEC | 14.79:1 | 4.5:1 (text) | pass |
| onSurface/surfaceContainerHigh | #191C1A | #E5E9E6 | 14.01:1 | 4.5:1 (text) | pass |
| onSurface/surfaceContainerHighest | #191C1A | #DFE3E0 | 13.25:1 | 4.5:1 (text) | pass |
| onSurfaceVariant/surfaceContainerHighest | #414944 | #DFE3E0 | 7.16:1 | 4.5:1 (text) | pass |
| inverseOnSurface/inverseSurface | #EEF1EF | #2E312F | 11.56:1 | 4.5:1 (text) | pass |
| inversePrimary/inverseSurface | #94D1BA | #2E312F | 7.57:1 | 4.5:1 (text) | pass |
| primary/surface | #0D4B34 | #F7FAF8 | 9.63:1 | 4.5:1 (text) | pass |
| outline/surface | #717973 | #F7FAF8 | 4.26:1 | 3:1 (ui) | pass |
| onSurfaceVariant/surfaceContainerLowest | #414944 | #FFFFFF | 9.28:1 | 4.5:1 (text) | pass |
| outline/surfaceContainerLowest | #717973 | #FFFFFF | 4.48:1 | 3:1 (ui) | pass |

### Dark

| Pair | Foreground | Background | Ratio | Minimum | Result |
|---|---|---|---|---|---|
| onPrimary/primary | #00382A | #94D1BA | 7.55:1 | 4.5:1 (text) | pass |
| onPrimaryContainer/primaryContainer | #B3EFD6 | #1E4F3E | 7.23:1 | 4.5:1 (text) | pass |
| onSecondary/secondary | #1C352E | #ABCEC2 | 7.72:1 | 4.5:1 (text) | pass |
| onSecondaryContainer/secondaryContainer | #CBE9DF | #324C44 | 7.21:1 | 4.5:1 (text) | pass |
| onTertiary/tertiary | #0C3820 | #98D4AD | 7.71:1 | 4.5:1 (text) | pass |
| onTertiaryContainer/tertiaryContainer | #B4F0C8 | #175131 | 7.19:1 | 4.5:1 (text) | pass |
| onError/error | #690005 | #FFB4AB | 7.71:1 | 4.5:1 (text) | pass |
| onErrorContainer/errorContainer | #FFDAD6 | #93000A | 7.23:1 | 4.5:1 (text) | pass |
| onBackground/background | #E2E3E0 | #121413 | 14.35:1 | 4.5:1 (text) | pass |
| onSurface/surface | #E2E3E0 | #121413 | 14.35:1 | 4.5:1 (text) | pass |
| onSurfaceVariant/surface | #C2C8C2 | #121413 | 10.86:1 | 4.5:1 (text) | pass |
| onSurface/surfaceContainerLowest | #E2E3E0 | #0D0F0D | 14.93:1 | 4.5:1 (text) | pass |
| onSurface/surfaceContainerLow | #E2E3E0 | #1A1C1B | 13.29:1 | 4.5:1 (text) | pass |
| onSurface/surfaceContainer | #E2E3E0 | #1E201F | 12.71:1 | 4.5:1 (text) | pass |
| onSurface/surfaceContainerHigh | #E2E3E0 | #282B29 | 11.10:1 | 4.5:1 (text) | pass |
| onSurface/surfaceContainerHighest | #E2E3E0 | #333634 | 9.48:1 | 4.5:1 (text) | pass |
| onSurfaceVariant/surfaceContainerHighest | #C2C8C2 | #333634 | 7.17:1 | 4.5:1 (text) | pass |
| inverseOnSurface/inverseSurface | #2E312F | #E2E3E0 | 10.20:1 | 4.5:1 (text) | pass |
| inversePrimary/inverseSurface | #0D4B34 | #E2E3E0 | 7.86:1 | 4.5:1 (text) | pass |
| primary/surface | #94D1BA | #121413 | 10.64:1 | 4.5:1 (text) | pass |
| outline/surface | #8C928D | #121413 | 5.82:1 | 3:1 (ui) | pass |
| onSurfaceVariant/surfaceContainerLowest | #C2C8C2 | #0D0F0D | 11.30:1 | 4.5:1 (text) | pass |
| outline/surfaceContainerLowest | #8C928D | #0D0F0D | 6.05:1 | 3:1 (ui) | pass |

### Accent colors on surfaces

`primary`, `secondary`, `tertiary` and `error` used as the foreground (text,
icons, component boundaries) on `background` and on
`surfaceContainerHighest`. The minimum is 3:1 for icons and components
(SC 1.4.11) and 4.5:1 for text. Each file was run twice, with `--kind ui`
and `--kind text`; every pair passed both runs. The tables are the
`--kind text` run, and the Reaches column says which minimum the pair meets.

#### Light

| Pair | Foreground | Background | Ratio | Minimum | Result | Reaches |
|---|---|---|---|---|---|---|
| primary/background | #0D4B34 | #F7FAF8 | 9.63:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| primary/surfaceContainerHighest | #0D4B34 | #DFE3E0 | 7.81:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| secondary/background | #206F59 | #F7FAF8 | 5.74:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| secondary/surfaceContainerHighest | #206F59 | #DFE3E0 | 4.65:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| tertiary/background | #00703F | #F7FAF8 | 5.89:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| tertiary/surfaceContainerHighest | #00703F | #DFE3E0 | 4.78:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| error/background | #BA1A1A | #F7FAF8 | 6.14:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| error/surfaceContainerHighest | #BA1A1A | #DFE3E0 | 4.98:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |

#### Dark

| Pair | Foreground | Background | Ratio | Minimum | Result | Reaches |
|---|---|---|---|---|---|---|
| primary/background | #94D1BA | #121413 | 10.64:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| primary/surfaceContainerHighest | #94D1BA | #333634 | 7.03:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| secondary/background | #ABCEC2 | #121413 | 10.86:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| secondary/surfaceContainerHighest | #ABCEC2 | #333634 | 7.18:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| tertiary/background | #98D4AD | #121413 | 10.88:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| tertiary/surfaceContainerHighest | #98D4AD | #333634 | 7.19:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| error/background | #FFB4AB | #121413 | 10.89:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |
| error/surfaceContainerHighest | #FFB4AB | #333634 | 7.19:1 | 4.5:1 (text) | pass | 4.5:1, text and icons |

### Adjusted values

None: every pair passes in both schemes. The failing values of the
references are not used:

| Pair | Source | Original | Ratio | Replaced by | Ratio |
|---|---|---|---|---|---|
| Text on #4BA48C (`secondaryContainer`) | `references/restaurante.md` | #FFFFFF | 3.00:1 | #00261A (decided) | 5.40:1 |
| Placeholder | `references/linear.md` | #9E9B9E on #FEFBFF | 2.67:1 | `onSurfaceVariant` #414944 on #FFFFFF (decided) | 9.28:1 |
| Field and button border | `references/linear.md` | #D3D0D4 on #FEFBFF | 1.48:1 | `outline` #717973 on #FFFFFF (decided) | 4.48:1 |

## Typography

Montserrat for every role of the M3 type scale (display, headline, title,
body, label), with the M3 sizes, line heights, letter spacing and weights
from `material3-compose`. Titles in sentence case; no `textTransform`
uppercase anywhere, unlike the restaurant site.

- Source: `references/restaurante.md` (body font of the site, loaded weights
  500, 600 and 700). License: SIL Open Font License 1.1, which allows
  bundling; the license text ships with the font files.
- Bundled weights: 400 (regular) and 500 (medium), which the M3 type scale
  uses, and 600 (semibold), decided in #38. `google/fonts` ships one
  variable font file; origin, hashes and license in
  `android/app/src/main/assets/licenses/montserrat/`. Any other weight is a
  new decision.
- TuskerGrotesk, the site's heading font, is not used: its license for use
  in an app was not checked.

LANDMINE: Montserrat is wider than Roboto at the same size, so pt-BR labels
wrap sooner. Check long labels in screenshots when the theme is applied.

## Shape, spacing and density

- Spacing: 4dp grid (decided). The restaurant site's spacing (10, 5, 17,
  7.5) is not used.
- Shape: M3 defaults (`material3-compose`), except buttons: 48dp tall with
  4dp corners (decided above). Screens use `AppButton`, `AppOutlinedButton` and
  `AppTextButton` from `ui/theme/Buttons.kt`, never a material3 button directly; another
  kind of button gets its wrapper there when a screen first needs it.
- Density: M3 defaults; touch targets at least 48dp.

## Patterns

| Need in this app | Material 3 component | Source |
|---|---|---|
| Login: one centered column, a field per line, the main action below at the same width, no app bar | `Column` with `OutlinedTextField`, `OutlinedSecureTextField` for the password, and `AppButton` | `references/linear.md` (layout only) |
| Sign-up and password reset: the login layout, one step per screen, with `TextButton`s below to go back | `FormColumn`, `FormTitle` and `FormError` (`ui/form`), shared with the login | `references/linear.md` (layout only) |
| Code from an email: the address in `onSurface` inside `onSurfaceVariant` text, then one field with the digits centered in `titleLarge` | `OutlinedTextField` with the number keyboard | `references/linear.md` (layout only) |
| Field with a hint inside | `OutlinedTextField` with `placeholder` in `onSurfaceVariant` | `references/linear.md`; color decided above |
| Main action | `Button` (`primary`) | `references/linear.md` |
| Secondary action next to the main one | `OutlinedButton` | `references/linear.md` |
| Go back or a low-emphasis action below a form | `TextButton` | `references/linear.md` |
| Confirmation of an action with a consequence (signing out with items to send) | `AlertDialog` with two `AppTextButton`s, the action on the right and "Cancelar" on its left | M3 default |
| Actions on one item of a list that has nothing to open, such as a staff member: a menu at the end of the item, with the action that takes something away last and in `error` | `IconButton` with `ic_more_vert`, `DropdownMenu` | M3 default |
| Screen that needs a connection (staff management): a progress indicator while it loads, then the reason and a retry in the center when it fails; a failed action shows its reason in `error` above the list | `CircularProgressIndicator`, `LinearProgressIndicator`, `AppButton` | M3 default |
| Code to hand over, such as an invite: in `titleLarge`, centered, with its expiry below. Neither back nor a tap outside closes it | `AlertDialog` with two `AppTextButton`s, the share on the right and "Fechar" on its left | M3 default |
| Tabs of the signed-in app | `NavigationBar` with an outlined Material Symbol per tab. The longest label shrinks down to 10sp instead of being cut, because Montserrat is wide | M3 default |
| Bar over the tabs: the sync indicator at the start, the avatar at the end, no title (the tab bar names the screen) | `TopAppBar` with an `AppTextButton` (icon and text) in the place of the title | M3 default |
| Avatar: the first letter of the username on `primaryContainer`, or the person icon (20dp) while a session has no username; a tap opens a menu with Conta and Sair | 32dp circle in an `IconButton`, `DropdownMenu` | M3 default |
| Choice of one option that applies at once, such as the theme: one line per option, the whole line takes the tap | `ListItem` with a `RadioButton` at the start, in a `selectableGroup` | M3 default |
| Choice of one option in a form, such as the type of a package: a field that opens a list, with its hint or its refusal below like the other fields. A field that the choice decides is filled and disabled, and its hint says why | `ExposedDropdownMenuBox` with a read-only `OutlinedTextField` | M3 default |
| Screen opened over the tabs, such as Conta | `TopAppBar` with the title and a back arrow, in the place of both bars | M3 default |
| List the manager adds to, such as Fornecedores: name in the headline, the rest below it, a divider between items. Staff gets the same list without the button, and a tap only where it opens something staff can read | `ListItem`, `HorizontalDivider`, `AddButton` (`ui/list`: `ExtendedFloatingActionButton` with icon and text), 88dp free under the last item | M3 default |
| List under its owner, such as the products of a supplier: the owner first, its name in `titleLarge` and the rest in `onSurfaceVariant`, with the edit of the owner below for the manager, then the list | `Text`, `AppTextButton`, then the list above | M3 default |
| Refusal of a whole form, such as saving what another phone deleted: the reason in `error` above the main action, which is disabled | `FormError` | M3 default |
| Editor opened over the tabs: the form layout from the top, the main action below the fields and, for what exists, the delete below it in `error` | `FormColumn` with `Arrangement.Top`, `AppButton`, `AppTextButton`, then `DeleteDialog` to confirm | M3 default |
| Count of the whole stock: the search stays above the list, with a button that clears it; in a window lower than 480dp, such as a phone on its side, it scrolls with the list. Each product has its name in `titleMedium`, its supplier right below in `bodySmall` and its description and last count in `bodyMedium`, all in `onSurfaceVariant`, then the units next to the button that adds a package, and the note behind a text button. The save is after the last product, and what it did shows in `primary` below the search | `OutlinedTextField` with an `IconButton` (`ic_close`), then `OutlinedTextField` and `AppOutlinedButton` in a `FlowRow` (the button goes below the field when both do not fit), `AppTextButton`, `AppButton`, then `AlertDialog` to confirm an incomplete count, or going back with one that is not saved | M3 default |
| Report: its period in `titleLarge`, its author and its send status, then the edits and the products under section titles in `titleSmall` and `primary`. Who can edit gets a hint and the button that adds a product above the products, and a tap on a product corrects it. "Editado" in the list is in `labelLarge` and `primary` | `ListItem`, `HorizontalDivider`, `AppOutlinedButton` | M3 default |
| Correction of one value: what it is about in `titleLarge`, the value of now in `onSurfaceVariant`, then an empty field for the new one and the save | `FormColumn` with `Arrangement.Top`, `OutlinedTextField`, `FormError`, `AppButton` | M3 default |
| Choice of one item of a long list: the search scrolls with the list, and a tap on an item goes on with it | `OutlinedTextField` with an `IconButton` (`ic_close`), `ListItem`, `HorizontalDivider` | M3 default |
| Order from a count: each product with its supplier, what was counted and how it is sold in `onSurfaceVariant`, then the field of its packages, or why it cannot be ordered in `error`. The button of the review is after the last product | `OutlinedTextField` as wide as the list, `AppButton` | M3 default |
| Review of an order: for each supplier its name, number and message, then the send and the copy at the same width. "Já aberto no WhatsApp" in `primary` under the number, and in `error` below it when the order changed after that. A supplier left without an order is named above the others, in `error` | `OutlinedTextField`, `AppButton`, then `AppOutlinedButton`; `ic_check` | M3 default |
| Text the user edited that no longer matches what it was built from: the notice in `error` below the field, with a button that builds it again. The text never changes by itself | `FormError`, `AppTextButton` | M3 default |
| Tonal highlight in the lighter brand green | `secondaryContainer` (#4BA48C) with `onSecondaryContainer` (#00261A) text; `FilledTonalButton` uses these roles by default | `references/restaurante.md`; decided above |

## Logo and name

- Name: Estoque Pantanal (decided), applied to `app_name` in #38.
- Logo and launcher icon: waiting for an SVG from the restaurant (open).
  The logo seen on the site is not taken from the capture.
