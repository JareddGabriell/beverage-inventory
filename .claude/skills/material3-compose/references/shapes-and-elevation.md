# Shapes and elevation (material3 1.5.0)

## Shape scale

`Shapes()` defaults (`ShapeDefaults`, from `ShapeTokens`):

| Slot | Corner |
|---|---|
| `extraSmall` | 4dp |
| `small` | 8dp |
| `medium` | 12dp |
| `large` | 16dp |
| `extraLarge` | 28dp |
| full | `CircleShape` |
| none | `RectangleShape` |

Components resolve a shape key through `MaterialTheme.shapes`, so changing a
slot in the theme changes every component that uses it. Keys with a side
(`ExtraSmallTop`, `ExtraLargeTop`, `LargeEnd`) use the same slot with the other
corners square.

## Components

| Component (default API) | Shape key | Container color | Elevation |
|---|---|---|---|
| `Button` (`ButtonDefaults.shape`) | full | `primary` | 0dp |
| `FilledTonalButton` | full | `secondaryContainer` | 0dp |
| `ElevatedButton` | full | `surfaceContainerLow` | 1dp |
| `OutlinedButton`, `TextButton` | full | | |
| `IconButton` (`IconButtonDefaults.standardShape`) | full | | |
| `FloatingActionButton` | `large` | `primaryContainer` | 6dp |
| `ExtendedFloatingActionButton` | `large` | `primaryContainer` | 6dp |
| `Card` (filled) | `medium` | `surfaceContainerHighest` | 0dp |
| `ElevatedCard` | `medium` | `surfaceContainerLow` | 1dp |
| `OutlinedCard` | `medium` | `surface` | 0dp |
| `AssistChip`, `FilterChip`, `InputChip`, `SuggestionChip` | `small` | | |
| `TextField` (filled) | `extraSmall`, top | `surfaceContainerHighest` | |
| `OutlinedTextField` | `extraSmall` | | |
| `DropdownMenu` (`MenuDefaults.shape`) | `extraSmall` | `surfaceContainer` | 3dp |
| `Snackbar` | `extraSmall` | `inverseSurface` | 6dp |
| Plain tooltip | `extraSmall` | `inverseSurface` | |
| `AlertDialog` | `extraLarge` | `surfaceContainerHigh` | 6dp |
| `ModalBottomSheet` (`BottomSheetDefaults.ExpandedShape`) | `extraLarge`, top | `surfaceContainerLow` | |
| Navigation drawer sheet (`DrawerDefaults.shape`) | `large`, end | modal: `surfaceContainerLow`; standard: `surface` | modal: 1dp; standard: 0dp |
| `NavigationBar` | | `surfaceContainer` | 3dp |
| `BottomAppBar` | none | `surfaceContainer` | 3dp |
| Top app bar | none | `surface`; `surfaceContainer` when content scrolls under it | 0dp |
| `SearchBar` input (`SearchBarDefaults.inputFieldShape`) | full | `surfaceContainerHigh` | 6dp |
| `Switch` track and handle, `Badge` | full | | |
| `ListItem` (`ListItemDefaults.shape`) | none | | |

Empty cells were not needed for this skill and were not checked.

Sizes read from the same tokens: buttons are 40dp tall
(`ButtonDefaults.MinHeight`), the baseline FAB is 56dp, chips are 32dp,
`OutlinedTextField` is 56dp and the small top app bar is 64dp. The minimum
touch target is 48dp (`LocalMinimumInteractiveComponentSize`).

## Elevation levels

`ElevationTokens`: level 0 = 0dp, 1 = 1dp, 2 = 3dp, 3 = 6dp, 4 = 8dp,
5 = 12dp.

The components above carry their own elevation. In screens, express
hierarchy by choosing a `surfaceContainer*` role (lowest, low, default, high,
highest), not by adding `tonalElevation`, `surfaceColorAtElevation` or
shadows.
