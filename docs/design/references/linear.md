# Reference: linear

| Field | Value |
|---|---|
| Source type | `third-party` |
| Origin | Mobbin (screenshot gallery), Linear iOS app, login flow |
| Captured | 2026-12-07 (sampled and measured); screenshots saved by hand by the human |
| Platform | iOS. Screen 01 is native; screens 02 to 06 show the product's web login page in an in-app browser on iOS |
| Input | Screenshots saved by hand, 6 files in `design-inputs/linear/login/` |
| Tools | `palette.py`, `contrast.py`, ImageMagick (`magick`) for pixel scans and bounding boxes |

Observations only. No logo, name, illustration, icon, trademark, accent color
as a brand color or text of this source reaches the product. The flow (social
login, email login, one-time code) is not ours; only the visual is recorded.

Left out on purpose:

- The iOS status bar, the in-app browser chrome (close button, address,
  page menu, back, share and reload controls) and the gallery's credit strip
  at the bottom of every file. Every sample uses `--region` inside the page
  content.
- The logo, the app icon and the dotted background of screen 01.

## Screens

Every file is 1180x2676 px: a 1180x2556 px phone screen plus a 120 px credit
strip added by the gallery. The scale is 3x [approx]: 1180 / 393pt, and
2556 / 3 = 852pt, the height of a 393x852pt iPhone. A native capture at that
size is 1179 px wide, so the gallery may have resized the image by 1 px; the
values below are divided by 3.

| File in `design-inputs/linear/login/` | Screen | Size (px) | Scale | How obtained |
|---|---|---|---|---|
| `01-welcome.png` | Native welcome screen, one call to action at the bottom | 1180x2676 | 3x [approx], 393pt wide | Gallery download |
| `02-login-options.png` | Web page: title and four stacked login buttons, one filled | 1180x2676 | 3x [approx] | Gallery download |
| `03-email-entry-empty.png` | Web page: title, empty text field with placeholder, button, text link | 1180x2676 | 3x [approx] | Gallery download |
| `04-email-entry-filled.png` | Same as 03 with typed text | 1180x2676 | 3x [approx] | Gallery download |
| `05-login-code-empty.png` | Web page: title, two lines of secondary text, empty code field, filled button, text link | 1180x2676 | 3x [approx] | Gallery download |
| `06-login-code-filled.png` | Same as 05 with a typed code | 1180x2676 | 3x [approx] | Gallery download |

## Palette

All values `sampled` with `palette.py` (color profile reported as sRGB, no
conversion needed). The files are PNG, but they passed through a gallery, so
an earlier lossy step cannot be ruled out. Text colors are the most frequent
dark cluster of a text region; anti-aliasing makes the edges lighter.

| Hex | Value | Where it appears | Share or count | Notes |
|---|---|---|---|---|
| #FEFBFF | sampled | Page background and text field fill (02 to 06) | 100% of a 1180x300 px band above and below the content of 02 | Near white with a slight violet tint |
| #FFFFFF | sampled | Fill of the outlined buttons (02, 03) | 100% of a region inside the button | Slightly whiter than the page |
| #D3D0D4 | sampled | 1 px hairline border of text fields and outlined buttons (02 to 06) | 1 px rows in column scans | Followed by a soft shadow of about 6 px below outlined buttons |
| #302D31 | sampled | Screen title, outlined button labels, text link, emphasized line of body text | 7.4% of the title region of 02 | Primary text |
| #303030 | sampled | Outlined button label (02) | 4.2% of the label region | Same role as #302D31 on #FFFFFF |
| #1B181C | sampled | Typed text in the email field (04) | 3.9% of the field text region | Darker than the title |
| #1A171A | sampled | Typed code in the code field (06) | 7.3% of the field text region | |
| #9E9B9E | sampled | Placeholder in the email field (03) | 7.4% of the field text region | |
| #9F9C9F | sampled | Placeholder in the code field (05) | 11.1% of the field text region | Same role as #9E9B9E |
| #5F5C5F | sampled | Secondary body text (05) | 7.2% of the text region | |
| #5B5BC8 | sampled | Fill of the filled buttons (02, 05) | 100% of a region inside the button | Observed only. The product's accent; NOT a candidate for our brand color (the brand color will be the restaurant green) |
| #5E5E60 | sampled | Small secondary line above the title (01) | 11.2% of the text region | Drawn over the dotted background, which is left out |
| #EBEBED | sampled | Background behind that line (01) | 66% of the text region | Recorded only to compute contrast; the dotted background itself is left out |
| #F3F0F3 | sampled | Fill of the bottom call-to-action button (01) | 100% of a region inside the button | |
| #333033 | sampled | Label of that button (01) | 13.9% of the label region | |

## Typography

Sizes in sp, all `[approx]`: measured on the screenshots (bounding box of
dark pixels, divided by 3) and converted from cap height or
ascender-to-descender extent. On 02 to 06 the text is drawn by a web page,
where 1pt is about 1 CSS px. The typeface is not recorded: the web page uses
a sans-serif web font and a monospace font in the code field; screen 01 is
native iOS text, most likely SF Pro, which is licensed for Apple platforms
only.

| Role seen | Size | Weight | Line height | Where |
|---|---|---|---|---|
| Screen title, centered | 20 [approx] | regular to medium | | 02 to 06 |
| Button label (filled and outlined) | 14 [approx] | medium | | 02 to 06 |
| Text field input and placeholder | 14 [approx] | regular | | 03, 04 |
| Secondary body text, centered | 14 [approx] | regular | 20 [approx] | 05 |
| Text link below the button | 14 [approx] | regular | | 03 to 06 |
| Code field input and placeholder, monospace, centered, letter-spaced | 19 [approx] | regular | | 05, 06 |
| Native title (the product name; size only) | 26 [approx] | bold | | 01 |
| Native secondary line above the title | 17 [approx] | regular | | 01 |
| Native call-to-action label | 17 [approx] | medium to semibold | | 01 |

Placeholder and typed text (03/04, 05/06) share size, weight and position;
only the color changes: #9E9B9E for the placeholder, #1B181C for the typed
text.

## Density and spacing

Values in dp, all `[approx]` (pixels divided by 3).

| Measure | Value | Where |
|---|---|---|
| Content column width (web page, centered) | 287 [approx] | 02 to 06 |
| Side margin of the content column | 53 [approx] | 02 to 06; a fixed web column, not a phone margin |
| Button height, filled and outlined | 48 [approx] | 02, 03, 05 (144 px) |
| Text field height | 46 [approx] | 03, 05 (138 px) |
| Vertical gap between stacked buttons | 16 [approx] | 02 (48 px) |
| Vertical gap between field and button | 16 to 19 [approx] | 03 (49 px), 05 (57 px) |
| Text field inner horizontal padding | 13 [approx] | 03 |
| Corner radius of buttons and fields | 4 [approx] | 02, 03 |
| Border of fields and outlined buttons | 1 device px, about 0.3 [approx] | 02 to 06 |
| Native call-to-action height | 56 [approx] | 01 (about 168 px) |
| Native call-to-action corner radius | Fully rounded (pill, about 28) [approx] | 01 |
| Native call-to-action side margin | 28 [approx] | 01 (about 84 px) |

## Observed patterns

- **Navigation:** no app bar, tab bar or back control of the page itself;
  each step is a full screen with one centered column. Screen 01 puts a
  single full-width call to action at the bottom. Screens 02 to 06 run in an
  in-app browser presented over the app; that browser chrome is platform UI
  and is left out.
- **Lists:** none.
- **Sheets:** none of the product's own (the in-app browser is platform UI).
- **Empty states:** none.
- **Forms:** one input per screen. Outlined field with a hairline border, a
  placeholder inside the field (no floating label, no helper text), the
  primary action directly below at the same width, and a text link below
  that to go back. The code field centers a monospace, letter-spaced value.
- **Buttons:** one filled accent button per screen at most; other actions
  are white outlined buttons with the same width, height and radius, stacked
  16dp apart. The buttons look the same with an empty and a filled field
  (03/04, 05/06): no disabled state is visible.
- **Hierarchy:** a centered title, optional secondary text in a lighter
  gray, then the controls. Large white space above and below.
- **Feedback and loading:** none seen.

## Translation to Material 3

From `.claude/skills/design-references/references/ios-to-m3.md`. Most
patterns here are web form patterns that the table does not cover; those rows
say so and are repeated in the open questions.

| Pattern here | Material 3 in Compose | Notes |
|---|---|---|
| Native bottom call to action (01) | Not in the table. Standard M3 `Button` | Open question: pill shape and 56dp height versus the M3 defaults |
| Filled accent button (02, 05) | Not in the table. Standard M3 `Button` (filled) | Color from our scheme, never #5B5BC8 |
| White outlined button (02, 03) | Not in the table. Standard M3 `OutlinedButton` | |
| Text link below the button | `TextButton` (the table uses it for dialog actions only) | |
| Outlined field with placeholder (03, 04) | Not in the table. Standard M3 `OutlinedTextField` with `placeholder` | M3 offers a floating `label`; the reference has none |
| Code field, monospace and centered (05, 06) | Not in the table | Our login has no one-time code; recorded as a visual only |
| One centered column per step, no app bar | Not in the table | Open question for our login screen |
| Large title | `headlineLarge` or `displaySmall` (table: Large Title) | Map by role; the M3 type scale is the source of truth |
| Body text | `bodyLarge` or `bodyMedium` (table: Body, Subheadline) | |

## Contrast

Pairs from the palette above, computed with `contrast.py --pairs`.

| Pair | Foreground | Background | Ratio | Minimum | Result |
|---|---|---|---|---|---|
| title-and-labels/page-bg | #302D31 | #FEFBFF | 13.23:1 | 4.5:1 (text) | pass |
| typed-text/field | #1B181C | #FEFBFF | 17.13:1 | 4.5:1 (text) | pass |
| typed-code/field | #1A171A | #FEFBFF | 17.31:1 | 4.5:1 (text) | pass |
| placeholder/field | #9E9B9E | #FEFBFF | 2.67:1 | 4.5:1 (text) | FAIL |
| code-placeholder/field | #9F9C9F | #FEFBFF | 2.64:1 | 4.5:1 (text) | FAIL |
| secondary-body/page-bg | #5F5C5F | #FEFBFF | 6.42:1 | 4.5:1 (text) | pass |
| outlined-button-label/fill | #303030 | #FFFFFF | 13.19:1 | 4.5:1 (text) | pass |
| purple-button-label/fill | #FFFFFF | #5B5BC8 | 5.56:1 | 4.5:1 (text) | pass |
| welcome-secondary/01-bg | #5E5E60 | #EBEBED | 5.43:1 | 4.5:1 (text) | pass |
| welcome-button-label/fill | #333033 | #F3F0F3 | 11.52:1 | 4.5:1 (text) | pass |
| field-border/page-bg | #D3D0D4 | #FEFBFF | 1.48:1 | 3:1 (ui) | FAIL |
| outlined-button-border/page-bg | #D3D0D4 | #FEFBFF | 1.48:1 | 3:1 (ui) | FAIL |
| purple-button-fill/page-bg | #5B5BC8 | #FEFBFF | 5.41:1 | 3:1 (ui) | pass |
| welcome-button-fill/01-bg | #F3F0F3 | #FEFBFF | 1.10:1 | 3:1 (ui) | FAIL |

WCAG does not require a minimum contrast for placeholder text that is not
the only label, but this reference has no other label in the field, so the
pair is checked as text. Adjusted values are a step 2 (`DESIGN.md`) task.

## Open questions

- The placeholders (2.67:1) and the hairline borders of fields and outlined
  buttons (1.48:1) fail AA. Keep the look with M3 roles that pass
  (`onSurfaceVariant` for the placeholder, `outline` for borders), or adjust
  the sampled grays?
- Shape: 4dp corners on the web buttons and fields, a pill on the native
  call to action. Which one, or the M3 default shapes?
- Height: 48dp buttons and 46dp fields here. Keep the M3 component defaults,
  or match these?
- Field labeling: placeholder only, as here, or an M3 floating `label`?
- Login layout: one centered column with no app bar, as here, for our login
  screen?
- Not one of the patterns in `ios-to-m3.md`: the filled, outlined and text
  buttons, the outlined field and the centered single-column step. Confirm
  the standard M3 components named above.
