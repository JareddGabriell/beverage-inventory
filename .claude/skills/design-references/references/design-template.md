# Template: docs/design/DESIGN.md

Step 2 of the skill. Start only after the human approved the reference
files. Copy everything below the line and remove the guidance in
parentheses. This file decides brand values; applying them to `Theme.kt`,
`Color.kt` and `Type.kt` is a separate issue.

---

# Design

Brand values for the Android app. The `material3-compose` skill reads this
file; everything not set here keeps the Material 3 default.

## Sources

| Reference file | Type | Used for |
|---|---|---|
| (`references/<source>.md`) | (`client-brand`) | (brand green, logo) |

## Decisions

### Decided

| Decision | Value | Decided by, where |
|---|---|---|
| (Brand color) | (#RRGGBB, from `references/<source>.md`) | (the human, issue #N, YYYY-MM-DD) |

### Open

(One question per line, with the options, for the human to decide. For
example: dynamicColor on or off; typeface; generator and scheme variant for
the roles not taken from a reference; dark mode values.)

- [ ] (Question?) Options: (a) ..., (b) ...

## Color roles

Origin: a reference file and its palette row, `generated` (name the
generator, its version and the scheme variant) or `M3 default`.

| Role | Light | Dark | Origin |
|---|---|---|---|
| primary | | | |
| onPrimary | | | |
| primaryContainer | | | |
| onPrimaryContainer | | | |
| secondary | | | |
| onSecondary | | | |
| secondaryContainer | | | |
| onSecondaryContainer | | | |
| tertiary | | | |
| onTertiary | | | |
| tertiaryContainer | | | |
| onTertiaryContainer | | | |
| error | | | |
| onError | | | |
| errorContainer | | | |
| onErrorContainer | | | |
| background | | | |
| onBackground | | | |
| surface | | | |
| onSurface | | | |
| surfaceVariant | | | |
| onSurfaceVariant | | | |
| surfaceContainerLowest | | | |
| surfaceContainerLow | | | |
| surfaceContainer | | | |
| surfaceContainerHigh | | | |
| surfaceContainerHighest | | | |
| surfaceDim | | | |
| surfaceBright | | | |
| inverseSurface | | | |
| inverseOnSurface | | | |
| inversePrimary | | | |
| outline | | | |
| outlineVariant | | | |
| scrim | | | |

## Contrast

Generated with `contrast.py --pairs`, one file per scheme. Each line of the
file is `LABEL FG BG KIND`, the content color first; this list gives the
label and the kind:

```
onPrimary/primary                           text
onPrimaryContainer/primaryContainer         text
onSecondary/secondary                       text
onSecondaryContainer/secondaryContainer     text
onTertiary/tertiary                         text
onTertiaryContainer/tertiaryContainer       text
onError/error                               text
onErrorContainer/errorContainer             text
onBackground/background                     text
onSurface/surface                           text
onSurfaceVariant/surface                    text
onSurface/surfaceContainerLowest            text
onSurface/surfaceContainerLow               text
onSurface/surfaceContainer                  text
onSurface/surfaceContainerHigh              text
onSurface/surfaceContainerHighest           text
onSurfaceVariant/surfaceContainerHighest    text
inverseOnSurface/inverseSurface             text
inversePrimary/inverseSurface               text
primary/surface                             text
outline/surface                             ui
```

`outlineVariant` is for decorative dividers and has no minimum.

### Light

(Paste the table from `contrast.py`.)

### Dark

(Paste the table from `contrast.py`.)

### Adjusted values

Only for pairs that fail. The human chooses between the two.

| Pair | Scheme | Original | Ratio | Adjusted | Ratio |
|---|---|---|---|---|---|
| | | | | | |

## Typography

(Typeface decision, or "M3 default". Deviations from the M3 type scale, each
with its source. Otherwise: "M3 type scale, `material3-compose`".)

## Shape, spacing and density

(Deviations from the M3 shape scale and the 4dp grid, each with its source.
Otherwise: "M3 defaults, `material3-compose`".)

## Patterns

| Need in this app | Material 3 component | Source |
|---|---|---|
| (navigation between 3 or 4 sections) | (`NavigationBar`) | (`references/<source>.md`) |

## Logo and name

(`client-brand` only: where the logo file comes from and where it is used.
The app name is a decision for the human.)
