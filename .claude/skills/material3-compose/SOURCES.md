# Sources

This skill was written for beverage-inventory (issue #31). It does not copy
any third-party skill. Token values were read from the compiled library, not
from documentation.

## Library

- `androidx.compose.material3:material3-android:1.5.0`, the version the
  Compose BOM `2026.11.01` (`android/gradle/libs.versions.toml`) resolves.
- Also `androidx.compose.foundation:foundation-layout-android:1.13.0` and
  `androidx.compose.ui:ui-android:1.13.0` for the APIs used in the example.
- Method: `classes.jar` from the AAR in the Gradle cache, read with
  `javap -p -c` (bytecode of each getter and static initializer). Checked on
  2026-12-05.

## Classes consulted

All under `androidx.compose.material3`, token classes under
`androidx.compose.material3.tokens`.

| Topic | Classes |
|---|---|
| Color roles | `ColorScheme` (getters), `ColorSchemeKt.contentColorFor` (container to content pairs), `ColorSchemeKt.surfaceColorAtElevation` (present and not deprecated in 1.5.0) |
| Type scale | `tokens.TypeScaleTokens`, `tokens.TypographyTokens`, `tokens.TypefaceTokens`, `Typography` (default constructor) |
| Shape scale | `tokens.ShapeTokens`, `ShapeDefaults`, `ShapesKt.fromToken` (shape key to `MaterialTheme.shapes` slot) |
| Elevation | `tokens.ElevationTokens` |
| Component shapes | `ButtonDefaults` (`shape`, `elevatedShape`, `filledTonalShape`, `outlinedShape`, `textShape`), `IconButtonDefaults.standardShape`, `FloatingActionButtonDefaults` (`shape`, `extendedFabShape`), `CardDefaults` (`shape`, `elevatedShape`, `outlinedShape`), `AlertDialogDefaults.shape`, `BottomSheetDefaults.ExpandedShape`, `TextFieldDefaults.shape`, `OutlinedTextFieldDefaults.shape`, `MenuDefaults.shape`, `SnackbarDefaults.shape`, `SearchBarDefaults.inputFieldShape`, `AssistChipDefaults.shape`, `FilterChipDefaults.shape`, `DrawerDefaults.shape`, `TooltipDefaults.plainTooltipContainerShape`, `ListItemDefaults.shape` |
| Component colors, elevations and sizes | `tokens.FilledButtonTokens`, `tokens.FilledTonalButtonTokens`, `tokens.ElevatedButtonTokens`, `tokens.OutlinedButtonTokens` (outline color), `tokens.ButtonSmallTokens` (height, round shape), `tokens.FabBaselineTokens`, `tokens.FabPrimaryContainerTokens`, `tokens.ExtendedFabPrimaryTokens`, `tokens.FilledCardTokens`, `tokens.ElevatedCardTokens`, `tokens.OutlinedCardTokens`, `tokens.DialogTokens`, `tokens.SheetBottomTokens`, `BottomSheetDefaults.ContainerColor`, `tokens.NavigationDrawerTokens`, `tokens.AssistChipTokens`, `tokens.FilterChipTokens`, `tokens.InputChipTokens`, `tokens.SuggestionChipTokens`, `tokens.FilledTextFieldTokens`, `tokens.OutlinedTextFieldTokens`, `tokens.MenuTokens`, `tokens.SnackbarTokens`, `tokens.PlainTooltipTokens`, `tokens.NavigationBarTokens`, `tokens.BottomAppBarTokens`, `tokens.AppBarTokens`, `tokens.AppBarSmallTokens`, `tokens.SearchBarTokens`, `tokens.SwitchTokens`, `tokens.BadgeTokens`, `tokens.ScrimTokens` |
| Sizes | `ButtonDefaults.MinHeight`, `InteractiveComponentSizeKt` (`LocalMinimumInteractiveComponentSize` default, `minimumInteractiveComponentSize` not marked experimental) |
| Opt-in status of the example APIs | `AppBarKt` (`TopAppBar` carries no `ExperimentalMaterial3Api` mark), `foundation.layout.WindowInsetsPaddingKt.consumeWindowInsets(PaddingValues)` |
| Spacing | No spacing token class exists under `material3.tokens` in 1.5.0 |

## Not token values

These statements come from outside the library and were not checked in it:

- The contrast ratios (4.5:1 for text; 3:1 for large text and for UI
  components and graphics) come from WCAG 2.x, success criteria 1.4.3 and
  1.4.11. Large text is WCAG's 18pt, or 14pt bold.
- The contrast of the current theme colors (the Android Studio template in
  `Theme.kt`) and of the M3 default scheme was not measured.
- The 4dp spacing grid is a project convention. material3 1.5.0 has no
  spacing tokens to check it against.
- The "use it for" guidance in the tables (for example `titleLarge` for top
  app bar titles) is project guidance, not a library value.

## Updating

When the Compose BOM changes, check the material3 version it resolves, read
the classes above again with `javap -p -c`, and update the tables and this
file in the same PR.
