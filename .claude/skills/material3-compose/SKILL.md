---
name: material3-compose
description: Use this skill for visual decisions in the Jetpack Compose UI of beverage-inventory (android/). It covers Material 3 color roles and contrast, the type scale, shapes, elevation, the 4dp spacing grid and a Compose audit checklist. Values are checked against androidx.compose.material3 1.5.0 (Compose BOM 2026.11.01). Use the edge-to-edge skill for insets, system bars and the IME.
---

# Material 3 for Compose (beverage-inventory)

Written for this project. Every token value here was read from
`androidx.compose.material3:material3` 1.5.0, the version the Compose BOM
2026.11.01 resolves. `SOURCES.md` names the classes consulted and the points
that are not token values.

## Precedence

1. `.claude/rules/` prevails over this skill (pt-BR strings, testing, TDD).
2. Insets, system bars, the IME and edge-to-edge behavior follow the
   `edge-to-edge` skill.
3. Visual decisions (color, type, shape, elevation, spacing) follow this skill.

## Brand values come from DESIGN.md

This skill defines no brand values: no brand colors, no typeface, no logo.

- Read brand values from `docs/design/DESIGN.md`.
- Do not invent colors. A color value that `DESIGN.md` does not give is a
  new decision there first; screens use the roles that
  `MaterialTheme.colorScheme` provides.
- Keep the Material 3 default shapes (`Shapes()`) until `DESIGN.md` decides
  otherwise. It has decided the buttons (#53): see Shape below.
- `DESIGN.md` exists and is applied (#38): `Color.kt` holds every role of
  both schemes, `Type.kt` sets Montserrat on the M3 type scale, and
  `Theme.kt` has no dynamic color. Change a value in `DESIGN.md` first, then
  in the code; `ThemeColorsTest` and `ThemeContrastTest` check the code
  against it.
- Dynamic color is off by a `DESIGN.md` decision. NEVER add it back on your
  own.

## Color

- Use roles from `MaterialTheme.colorScheme`, never a raw `Color(0x...)`
  outside `ui/theme/`.
- Put content on its paired role. Material 3 pairs each container with one
  content color (`contentColorFor`), for example `primary` / `onPrimary`,
  `surfaceContainer` / `onSurface`, `inverseSurface` / `inverseOnSurface`.
  The full table is in `references/color-roles.md`.
- `onSurfaceVariant` is for lower-emphasis text and icons on surfaces.
  `outline` is for boundaries that must be seen (the `OutlinedTextField`
  border); `outlineVariant` is for dividers and the `OutlinedButton` border.
- `error` / `onError` and `errorContainer` / `onErrorContainer` mark errors,
  for example a count that failed to sync.

### Contrast (WCAG 2.x AA)

| What | Minimum ratio |
|---|---|
| Body text and labels | 4.5:1 |
| Large text (18pt, or 14pt bold) | 3:1 |
| UI components and meaningful graphics (borders of inputs, icons that carry meaning, focus indicators) | 3:1 |

The role pairs are designed to meet these ratios, but a ratio is a property of
the final colors. Measure it (a contrast checker on the two hex values, or
Android Studio's accessibility checks) whenever `DESIGN.md` sets brand colors
or a screen pairs roles outside the table. Do not assume.

## Typography

Use `MaterialTheme.typography.<style>`; never set `fontSize` or `fontWeight`
by hand in a screen. Defaults in 1.5.0 (all `FontFamily.SansSerif`):

| Role | Use it for |
|---|---|
| `headlineSmall` (24/32sp) | Screen-level headings in content |
| `titleLarge` (22/28sp) | Top app bar titles |
| `titleMedium` (16/24sp, medium) | Card and list section titles |
| `bodyLarge` (16/24sp) | Main text, list item headlines, text field input |
| `bodyMedium` (14/20sp) | Supporting text |
| `labelLarge` (14/20sp, medium) | Buttons |
| `labelMedium` / `labelSmall` (12 and 11sp, medium) | Chips, badges, captions |

All 15 styles with size, line height, weight and tracking:
`references/typography.md`. `Type.kt` keeps these values and sets the
bundled Montserrat (weights 400, 500 and 600) on every style; changing the
type scale is a `DESIGN.md` decision.

## Shape

Components read their shape from `MaterialTheme.shapes`, so a component takes
the theme's slot unless a screen overrides it. Defaults:
`extraSmall` 4dp, `small` 8dp, `medium` 12dp, `large` 16dp, `extraLarge` 28dp,
plus `CircleShape` (full) and `RectangleShape` (none).

| Component | Shape |
|---|---|
| `Button` (all five types), `IconButton`, `SearchBar` input, `Switch`, `Badge` | full |
| `FloatingActionButton`, `ExtendedFloatingActionButton` | `large` (16dp) |
| `Card`, `ElevatedCard`, `OutlinedCard` | `medium` (12dp) |
| `AssistChip`, `FilterChip`, `InputChip`, `SuggestionChip` | `small` (8dp) |
| `OutlinedTextField`, `DropdownMenu`, `Snackbar`, plain tooltip | `extraSmall` (4dp) |
| `TextField` (filled) | `extraSmall`, top corners only |
| `AlertDialog` | `extraLarge` (28dp) |
| `ModalBottomSheet` | `extraLarge`, top corners only |
| Navigation drawer sheet | `large`, end corners only |
| `ListItem`, top app bar | none |

Do not pass a `shape` to a component to restyle it in one screen. A shape
change belongs in the theme's `Shapes`, decided in `DESIGN.md`. Buttons are
the exception: material3 buttons do not read a `Shapes` slot, so the button
decision of `DESIGN.md` (48dp, 4dp corners) lives in `ui/theme/Buttons.kt`,
and screens use `AppButton` and `AppTextButton` from there. Full table with
token names: `references/shapes-and-elevation.md`.

## Elevation and surfaces

Express hierarchy with the `surfaceContainer*` roles, not with tonal overlays.
From lowest to highest emphasis: `surfaceContainerLowest`,
`surfaceContainerLow`, `surfaceContainer`, `surfaceContainerHigh`,
`surfaceContainerHighest`; `surface` is the screen background.

- The components already use them: filled `Card` on
  `surfaceContainerHighest`, `ElevatedCard` on `surfaceContainerLow`,
  `NavigationBar` and `BottomAppBar` on `surfaceContainer`, `AlertDialog` on
  `surfaceContainerHigh`, `DropdownMenu` on `surfaceContainer`.
- For a custom container, pick a role from that list and pair it with
  `onSurface`. Do not use `tonalElevation` or `surfaceColorAtElevation` to
  create hierarchy.
- Shadow elevation levels are 0, 1, 3, 6, 8 and 12dp. Keep the component
  default; do not add shadows to separate content.

Component colors and elevations: `references/shapes-and-elevation.md`.

## Spacing: 4dp grid

- Every padding, gap and size you write is a multiple of 4dp.
- material3 1.5.0 has no spacing tokens. When a screen needs the same value in
  more than one place, use the project's spacing object in `ui/theme/` if it
  exists, or propose adding one in that screen's issue; do not scatter the
  same literal.
- Prefer component defaults and insets over literals: `innerPadding` from
  `Scaffold`, `ButtonDefaults.ContentPadding`, `ListItem` paddings.

## Touch targets

Interactive elements are at least 48dp x 48dp (material3's
`LocalMinimumInteractiveComponentSize` default). Material components enforce
it. For a custom clickable, add `Modifier.minimumInteractiveComponentSize()`
or size it to 48dp. Material3 buttons are 40dp tall but keep a 48dp touch area;
the app's buttons (`ui/theme/Buttons.kt`) are 48dp tall by a `DESIGN.md` decision.

## Example

Insets follow `edge-to-edge`: `innerPadding` goes to the list's
`contentPadding`, not to a parent `Modifier.padding`.

```kotlin
@Composable
fun SupplierListScreen(
    uiState: SupplierListUiState,
    onSupplierClick: (SupplierId) -> Unit,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.suppliers_title)) }) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().consumeWindowInsets(innerPadding),
            contentPadding = innerPadding,
        ) {
            items(uiState.suppliers, key = { it.id.value }) { supplier ->
                ListItem(
                    headlineContent = { Text(supplier.name) },
                    supportingContent = {
                        Text(
                            pluralStringResource(
                                R.plurals.supplier_product_count,
                                supplier.productCount,
                                supplier.productCount,
                            ),
                        )
                    },
                    modifier = Modifier.clickable { onSupplierClick(supplier.id) },
                )
            }
        }
    }
}
```

- All text comes from pt-BR resources (`stringResource`, `pluralStringResource`);
  `supplier.name` is data, not UI text.
- No colors, sizes or shapes are set: `TopAppBar`, `ListItem` and the theme
  provide them.

## Screenshots

A visual change (color, type, shape, spacing, insets) changes the Roborazzi
screenshots in `android/app/src/test/screenshots/`, and `./gradlew test` fails
with "is changed". From `android/`, run `./gradlew recordRoborazziDebug`, look
at every changed image, and commit only images you have reviewed. A recorded
image is an approval, not a fix for a red test (`.claude/rules/testing.md`).

## Audit checklist

- [ ] No `Color(0x...)`, `Color.Red` or other literal color outside
      `ui/theme/`. Find them with `git grep -nE 'Color\((0x|[0-9]|red *=)|Color\.[A-Z][a-z]+' -- 'android/**/*.kt' ':!android/**/ui/theme/**'`.
      `Color.Unspecified` and `Color.Transparent` are allowed.
- [ ] Every color is a `MaterialTheme.colorScheme` role, and content uses the
      paired `on*` role (`references/color-roles.md`).
- [ ] Contrast checked: 4.5:1 for text, 3:1 for large text and UI components.
- [ ] Text uses `MaterialTheme.typography` styles; no `fontSize` or
      `fontWeight` in screens.
- [ ] No loose `dp` where a component default, `innerPadding` or a spacing
      constant fits; every value written is a multiple of 4dp.
- [ ] No `shape =` overrides in screens; shapes come from the theme.
- [ ] Hierarchy uses `surfaceContainer*` roles, not `tonalElevation`.
- [ ] Every interactive element has a touch target of at least 48dp.
- [ ] All user-facing text is in `res/values/strings.xml`, in pt-BR, read with
      `stringResource` or `pluralStringResource`. Icons that carry meaning have
      a `contentDescription` from resources; decorative ones pass `null`.
- [ ] Insets follow `edge-to-edge`.
- [ ] Changed screenshots recorded with `recordRoborazziDebug` and reviewed.
- [ ] From `android/`, `./gradlew assembleDebug lintDebug test` passes (the CI
      `android` job).

## Out of scope

Web, Flutter, foldables and large-screen layouts, the M3 Expressive APIs
(button sizes and shape morphing, `MotionScheme`, the `*Increased` corner
slots), and product claims about Material that were not checked in the
library.
