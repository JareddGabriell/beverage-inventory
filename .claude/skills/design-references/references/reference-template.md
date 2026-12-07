# Template: docs/design/references/<source>.md

Copy everything below the line. Remove the guidance in parentheses. Write in
English. Third-party screenshots stay in `design-inputs/<source>/` and are
never committed; this file only describes them.

---

# Reference: <source>

| Field | Value |
|---|---|
| Source type | `third-party` or `client-brand` |
| Origin | (gallery and app name, or the URL the human gave) |
| Captured | (YYYY-MM-DD) |
| Platform | (iOS, Android, web desktop 1440px, web 375px) |
| Input | (screenshots saved by hand, N files; or `capture-url.mjs`) |
| Tools | (`palette.py`, `styles.py`, Playwright version, Chromium version) |

(For `third-party`:) Observations only. No logo, name, illustration, icon,
trademark, accent color as a brand color or text of this source reaches the
product.

(For `client-brand`:) Colors, logo and name may be used in the product.

## Screens

| File in `design-inputs/<source>/` | Screen | Size (px) | Scale | How obtained |
|---|---|---|---|---|
| (list-01.png) | (list of items) | (1179x2556) | (3x, 393pt wide) | (gallery download) |

## Palette

`exact` is a computed style or CSS custom property. `sampled` is read from
screenshot pixels with `palette.py` (profile handling as it reported).

| Hex | Value | Where it appears | Share or count | Notes |
|---|---|---|---|---|
| (#FFFFFF) | (sampled) | (screen background) | (61% of list-01) | |

## Typography

Sizes in sp. `[approx]` when measured on a screenshot.

| Role seen | Size | Weight | Line height | Where |
|---|---|---|---|---|
| (screen title) | (34 [approx]) | (bold) | | (list-01) |

## Density and spacing

Values in dp. `[approx]` when measured on a screenshot.

| Measure | Value | Where |
|---|---|---|
| (list row height) | (44 [approx]) | (list-01) |
| (screen side margin) | (16 [approx]) | |
| (corner radius of cards) | (12 [approx]) | |

## Observed patterns

- **Navigation:** (what the screens show)
- **Lists:**
- **Sheets:**
- **Empty states:**
- **Other:** (forms, search, feedback, loading)

## Translation to Material 3

From `.claude/skills/design-references/references/ios-to-m3.md`. Anything
without an equivalent there goes to the open questions.

| Pattern here | Material 3 in Compose | Notes |
|---|---|---|
| (tab bar with 4 tabs) | (`NavigationBar`) | |

## Contrast

(Every text pair seen in the source, and the boundaries of fields and
buttons, written to a pairs file and run with `contrast.py --pairs FILE`.
Paste the table. Kind: `text` by default; `large` only for 24px, or 18.66px
at weight 700; `ui` for borders and fills that identify a control. Say which
pairs fail. Adjusted values are a step 2 (`DESIGN.md`) task, not this file's.)

| Pair | Foreground | Background | Ratio | Minimum | Result |
|---|---|---|---|---|---|
| (title/page-bg) | (#302D31) | (#FEFBFF) | (13.23:1) | (4.5:1 (text)) | (pass) |

## Open questions

- (Questions for the human that this source raises.)
