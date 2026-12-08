# Origin of the bundled Montserrat

The app bundles Montserrat so that it shows the brand typeface offline from
the first launch (`docs/design/DESIGN.md`, Typography). No downloadable fonts.

| | |
|---|---|
| Repository | https://github.com/google/fonts |
| Path | `ofl/montserrat/` |
| Commit | `26975696d3c3e450ebae6be2da3f2b86ad65500e` (2026-11-18, "Montserrat: fix links in DESCRIPTION.en_us.html"), the latest commit touching `ofl/montserrat/` on 2026-12-07 |
| Upstream source | https://github.com/JulietaUla/Montserrat at `cc8daf2e7085006b9c112542fc82b58afc13521d` (from `METADATA.pb` at the same commit) |
| Copied on | 2026-12-07 (issue #38) |
| Designers | Julieta Ulanovsky, Sol Matas, Juan Pablo del Peral, Jacques Le Bailly |
| License | SIL Open Font License 1.1, in `OFL.txt` next to this file (unchanged). No Reserved Font Name |

## Files

| Upstream file | In this repository | SHA-256 |
|---|---|---|
| `ofl/montserrat/Montserrat[wght].ttf` | `android/app/src/main/res/font/montserrat_wght.ttf` | `0f7b311b2f3279e4eef9b2f968bcdbab6e28f4daeb1f049f4f278a902bcd82f7` |
| `ofl/montserrat/OFL.txt` | `android/app/src/main/assets/licenses/montserrat/OFL.txt` | `8b7141c03fa4f8d44e6345d5d4931709290f0f67875e452e95ac1fd3a027802e` |

The git blob ids of both files match the ones the GitHub API lists for that
commit (`c97aca18592834d8706549c279cb8d5ac5d85f69` for the font,
`fe576a2ee1f96353b05d030c0b7620d525cc53a8` for the license).

The font is copied byte for byte; only the file name changed, because Android
resource names allow only lowercase letters, digits and underscores. The
italic file is not bundled.

## Weights

`google/fonts` ships Montserrat only as a variable font (wght axis 100 to 900),
not as static files per weight. `Type.kt` declares weights 400, 500 and 600
from this one file, each with its wght variation setting.

LANDMINE: the default of the wght axis is 100 (Thin). A `Font` without a wght
setting renders as Thin. `ThemeTypographyTest` checks the setting of each
weight.

The font has the `tnum` (tabular figures) OpenType feature, which the open
question on tabular figures in `DESIGN.md` asked to check.

## Updating

Download the files from a newer pinned commit, check their git blob ids
against the GitHub API, update the table above, run
`./gradlew recordRoborazziDebug` from `android/` and review the screenshots.
