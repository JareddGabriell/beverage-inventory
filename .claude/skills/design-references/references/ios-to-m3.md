# iOS patterns and their Material 3 equivalents

The Compose components below were checked in
`androidx.compose.material3:material3` 1.5.0, the version the Compose BOM
2026.11.01 resolves (`classes.jar` read with `javap`, 2026-12-05). "Opt-in"
means the function carries `@ExperimentalMaterial3Api` there. Component
sizes, shapes and colors come from `material3-compose`, not from the iOS
screen.

The iOS sizes in the second table are Apple's defaults as published in the
Human Interface Guidelines. They were not checked in this repository; use
them to read a screenshot, never as values for the app.

## Patterns

| iOS | Material 3 in Compose | Notes |
|---|---|---|
| Tab bar | `NavigationBar` with `NavigationBarItem` | 3 to 5 destinations. Labels from pt-BR resources |
| Navigation bar, standard title | `TopAppBar` | Title in `titleLarge` |
| Navigation bar, large title that collapses on scroll | `MediumTopAppBar` or `LargeTopAppBar` with `TopAppBarDefaults.exitUntilCollapsedScrollBehavior()` | |
| Back chevron and edge swipe | `TopAppBar` `navigationIcon` with an auto-mirrored back arrow, plus the system back gesture | Do not draw a custom swipe-back; Android handles back |
| Toolbar at the bottom | `BottomAppBar` | |
| Table view, grouped or inset grouped | `LazyColumn` of `ListItem`, sections with a header `Text` and `HorizontalDivider` or a `Card` per group | Respect `innerPadding` (`edge-to-edge`) |
| Disclosure chevron on a row | `ListItem` `trailingContent` icon, or nothing | Android rows rarely show a chevron; whole row is clickable |
| Swipe actions on a row | `SwipeToDismissBox` | Also offer the action somewhere visible (menu or detail screen); swipe is hard to discover on Android |
| Pull to refresh | `PullToRefreshBox` (`androidx.compose.material3.pulltorefresh`) | In this app refresh means sync; data still comes from Room (`offline-sync.md`) |
| Sheet with detents, action sheet | `ModalBottomSheet` | Opt-in in 1.5.0 |
| Alert | `AlertDialog` | Confirm and dismiss buttons are `TextButton` |
| Context menu, pull-down menu | `DropdownMenu` with `DropdownMenuItem` | |
| Pop-up button, picker for a few options | `ExposedDropdownMenuBox` | |
| Segmented control, switching a filter | `SingleChoiceSegmentedButtonRow` with `SegmentedButton` | |
| Segmented control, switching views of a screen | `PrimaryTabRow` or `SecondaryTabRow` | |
| Search field in the navigation bar | `SearchBar` with `rememberSearchBarState()` and `SearchBarDefaults.InputField` | The overload that takes `query` and `active`, and `DockedSearchBar`, are opt-in and deprecated in 1.5.0 |
| Toggle | `Switch` | |
| Badge on a tab or icon | `BadgedBox` with `Badge` | |
| Floating add button | `FloatingActionButton` or `ExtendedFloatingActionButton` | `Scaffold` `floatingActionButton` slot |
| HUD, toast | `Snackbar` through `SnackbarHost` | |
| Stepper (- and +) | No M3 component: two `IconButton` and the value between them | Each button keeps the 48dp touch target |
| SF Symbols | Material Symbols | SF Symbols are licensed for Apple platforms only; never copy them |
| Empty state | No M3 component: a `Column` with an icon, a `titleMedium` or `bodyLarge` text and a `Button` | Text from pt-BR resources |

## Sizes, to read an iOS screenshot

| iOS (default) | Value | Closest M3 (material3 1.5.0) |
|---|---|---|
| Minimum touch target | 44 x 44pt | 48 x 48dp |
| Navigation bar | 44pt | Top app bar 64dp |
| Tab bar | 49pt, above the home indicator | `NavigationBar` |
| Default table row | 44pt | `ListItem` |
| Large Title | 34pt | `headlineLarge` 32sp or `displaySmall` 36sp |
| Title 1 | 28pt | `headlineMedium` 28sp |
| Title 2 | 22pt | `titleLarge` 22sp |
| Title 3 | 20pt | `titleLarge` 22sp |
| Headline | 17pt semibold | `titleMedium` 16sp medium |
| Body | 17pt | `bodyLarge` 16sp |
| Callout | 16pt | `bodyLarge` 16sp |
| Subheadline | 15pt | `bodyMedium` 14sp |
| Footnote | 13pt | `bodySmall` 12sp |
| Caption 1 | 12pt | `bodySmall` or `labelMedium` 12sp |
| Caption 2 | 11pt | `labelSmall` 11sp |

Map a type style by role, not by exact size: the M3 scale is the source of
truth, and a different size is a `DESIGN.md` decision.
