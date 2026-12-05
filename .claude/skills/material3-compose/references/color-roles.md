# Color roles and pairs (material3 1.5.0)

`ColorScheme` in material3 1.5.0 has these roles. The "content" column is the
color `contentColorFor` returns for that container, which is also what the
components use. Put text and icons on a container in its content color only.

## Accent

| Container | Content | Use |
|---|---|---|
| `primary` | `onPrimary` | High-emphasis fills: the main action, `Button`, selected states |
| `primaryContainer` | `onPrimaryContainer` | Standout containers, `FloatingActionButton` |
| `secondary` | `onSecondary` | Less prominent fills |
| `secondaryContainer` | `onSecondaryContainer` | `FilledTonalButton` |
| `tertiary` | `onTertiary` | Contrasting accents that balance primary and secondary |
| `tertiaryContainer` | `onTertiaryContainer` | Contrasting containers |
| `error` | `onError` | Error fills |
| `errorContainer` | `onErrorContainer` | Error containers, such as a banner for a failed sync |

`inversePrimary` is the action color on `inverseSurface`: the `Snackbar`
action label uses it, and the `Snackbar` text uses `inverseOnSurface`.

## Surfaces

| Container | Content |
|---|---|
| `background` | `onBackground` |
| `surface` | `onSurface` |
| `surfaceVariant` | `onSurfaceVariant` |
| `surfaceDim`, `surfaceBright` | `onSurface` |
| `surfaceContainerLowest`, `surfaceContainerLow`, `surfaceContainer`, `surfaceContainerHigh`, `surfaceContainerHighest` | `onSurface` |
| `inverseSurface` | `inverseOnSurface` |

`onSurfaceVariant` is also valid for lower-emphasis text and icons on any
surface role.

## Fixed accents

Fixed roles keep the same color in light and dark themes.

| Container | Content |
|---|---|
| `primaryFixed`, `primaryFixedDim` | `onPrimaryFixed` (`onPrimaryFixedVariant` for lower emphasis) |
| `secondaryFixed`, `secondaryFixedDim` | `onSecondaryFixed` (`onSecondaryFixedVariant`) |
| `tertiaryFixed`, `tertiaryFixedDim` | `onTertiaryFixed` (`onTertiaryFixedVariant`) |

Use them only when `DESIGN.md` asks for a color that must not change with the
theme.

## Other roles

| Role | Use |
|---|---|
| `outline` | Boundaries that must be seen: the `OutlinedTextField` border (`primary` when focused) |
| `outlineVariant` | Dividers, separators and the `OutlinedButton` border |
| `scrim` | Behind modal sheets and drawers (the components apply it) |
| `surfaceTint` | Used by the library for tonal elevation; do not use it in screens |

## Contrast

WCAG 2.x AA: 4.5:1 for text, 3:1 for large text (18pt, or 14pt bold) and for
UI components and meaningful graphics. The pairs above are the ones Material
designs for contrast; measure the final colors whenever `DESIGN.md` sets them
or a screen pairs roles outside these tables.
