# Origin of this skill

| | |
|---|---|
| Repository | https://github.com/android/skills |
| Path | `system/edge-to-edge/` |
| Commit | `34c494c3338b336e14c8b7af7f64da7c119a7884` (2026-12-04, "Bump plugin version to v1.0.25") |
| Last upstream change to `SKILL.md` | `ac4238481a4837fd6c8387f32116706293ee81a7` (2026-09-07); the skill metadata says `last-updated: '2026-08-24'` |
| Copied on | 2026-12-05 (issue #29) |
| Upstream author | Google LLC |
| License | Apache License 2.0, in `LICENSE.txt` (the repository's `LICENSE.txt` at the same commit, unchanged) |

SHA-256 of the upstream files at that commit:

- `system/edge-to-edge/SKILL.md`: `4ca04cb6a5330b96e51410bc815f878b4ca642fba46fe5e1ad724c94e04d6eb8`
- `LICENSE.txt`: `58d1e17ffe5109a7ae296caafcadfdbe6a7d176f0bc4ab01e12a689b0499d8bd`

## Changes to `SKILL.md`

Apache-2.0 section 4(b) asks modified files to carry a notice that they were changed. `SKILL.md` has one below its frontmatter, and the changes are:

1. Added the modification notice below the frontmatter, with the precedence of `.claude/rules/`.
2. Removed `SmallTopAppBar` from the list of Material 3 components that handle insets: it does not exist in material3 1.5.0 (Compose BOM 2026.11.01).
3. Removed the Material 2 guidance (the `windowInsets` parameter for `BottomAppBar`, `TopAppBar` and `BottomNavigation`, and its three `TopAppBar` options): the app uses Material 3 only.
4. Replaced the `WindowCompat.enableEdgeToEdge` part of "Navigation Bar Contrast & System Bar Icons" (the `isAppearanceLight*` rule and its theme sample) with a note that the app calls `enableEdgeToEdge()` from `ComponentActivity`, which sets the icon colors.
5. Replaced the hard-coded `Text("Login")` in the `safeDrawingPadding` sample with `Text(stringResource(R.string.sign_in))`: user-facing text comes from pt-BR string resources (`.claude/rules/android-architecture.md`).
6. Added the section "Screenshots (Roborazzi)": inset changes alter the screenshots, which must be recorded again and reviewed.
7. In the checklist, added the screenshot item and replaced `./gradlew build` with `./gradlew assembleDebug lintDebug test`, run from `android/` (the CI `android` job).

The rest of the text is unchanged.

## Updating

Copy the new upstream `SKILL.md` at a pinned commit, apply the changes above again, check the APIs it names against the Compose BOM in `android/gradle/libs.versions.toml`, and update this file (commit, dates, hashes, changes).
