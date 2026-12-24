# Continuous integration

GitHub Actions repeats the local git hook checks on every PR, builds the modules that changed, and scans for secrets. The workflows live in `.github/workflows/`.

## Workflows

| Workflow | Trigger | Jobs |
|---|---|---|
| `ci.yml` | PR to `main`, push to `main`, manual | `changes`, `server`, `android`, `policy`, `shellcheck`, `actionlint`, `secret-scan`, `compose-validate` |
| `pr-title.yml` | PR opened, edited, reopened or updated | `pr-title` |
| `nightly.yml` | Every day at 03:17 (America/Sao_Paulo), manual | `server-mutation` (PIT), `android-mutation` (PIT) |

## Jobs in `ci.yml`

| Job | Runs | What it does |
|---|---|---|
| `changes` | always | On a PR, lists the changed files and tells the module jobs, and the tests of `compose-validate`, whether to run |
| `server` | PR that changes `server/**` or `ci.yml`; every push to `main` | JDK 25 Temurin, `./gradlew build`: compile with Error Prone, `test` (unit, property, architecture), `integrationTest` (`@QuarkusTest` on PostgreSQL through Dev Services and Testcontainers), JaCoCo report, PMD, CPD, SpotBugs. Uploads the coverage report (`server-coverage`) on every run, and the test and analysis reports (`server-reports`) when it fails. See `docs/testing/README.md` |
| `android` | PR that changes `android/**` or `ci.yml`; every push to `main` | JDK 25 Temurin (the daemon JVM in `android/gradle/gradle-daemon-jvm.properties`), `./gradlew assembleDebug lintDebug test assembleRelease :app:checkReleaseR8Scope :app:koverXmlReport :app:koverHtmlReport`: `test` runs the JVM unit and property tests of `:core:domain` and the debug unit tests of `:app` (plain JVM, Robolectric, Compose UI, Room, work-testing and the Roborazzi screenshot verification). `assembleRelease` builds the unsigned release APK with R8 on the whole app, and `checkReleaseR8Scope` fails when R8 left the app's own classes out (see `android/app/build.gradle.kts`). Then fails if the build created or changed a file in `android/app/schemas` that is not committed. Uploads the Kover report as `android-coverage` on every run, and the lint, test and Roborazzi reports as `android-reports` when it fails |
| `policy` | always | `.githooks/run-tests.sh`; `commit-subject.sh`, `no-ai-coauthor.sh` and `no-emoji.sh` with `--range` on the PR commits (or the pushed commits on `main`); `no-emoji.sh --tracked`. On `main` the squash commit subject ends with the ` (#N)` that GitHub appends; `commit-subject.sh` leaves that final suffix out of the 72 characters, so a title that passed `pr-title` also passes here |
| `shellcheck` | always | ShellCheck on every tracked `*.sh` file or file with a shell shebang under `.githooks/`, `.claude/hooks/`, `.claude/skills/` and `infra/`, with `.shellcheckrc` |
| `actionlint` | always | actionlint on every `*.yml` and `*.yaml` file in `.github/workflows/`, including the `run:` scripts through the pinned ShellCheck |
| `secret-scan` | always | Betterleaks on the whole git history, with the same flags and files as `.githooks/pre-push`. It needs `.gitleaksignore` (see below) |
| `compose-validate` | always | Copies `infra/.env.example` to `infra/.env` and runs `docker compose -f infra/docker-compose.yml config -q`. On a PR that changes `infra/**`, `server/**` or `ci.yml`, and on every push to `main`, it then runs `infra/run-tests.sh`: the `.env.example` check, and on throwaway containers the health of the `server` service (it builds `server/Dockerfile`), the `backup` service and the backup and restore scripts (#70, `docs/deployment.md`). The tests run in this job because it is already a required check; a step skipped by its `if` leaves the job green |

A PR that touches only `docs/` runs `changes` and the shared jobs; `server` and `android` show as skipped.

LANDMINE: the module jobs are filtered inside the workflow, with the `changes` job, not with `on.pull_request.paths`. A job skipped by its `if` condition reports success to a required status check. A workflow that never starts leaves its required checks pending, and the PR cannot be merged.

`pr-title` runs `.githooks/checks/pull-request.sh` on the PR title and description, because the squash merge turns the title into the commit subject on `main` and the description into the commit body (see [Repository settings](#repository-settings)):

- title: `commit-subject.sh --subject`, `no-emoji.sh` and `no-ai-coauthor.sh`
- description: `no-emoji.sh --text` and `no-ai-coauthor.sh --text`, which check every line, Markdown headings that start with `#` included (`--file` skips `#` lines, as git does for commit messages), and no HTML comments (`<!--`)

The workflow runs on `opened`, `edited`, `reopened` and `synchronize`, so editing the title or the description runs the check again. The author, title and description reach the script through `env` and stdin, never through `${{ }}` inside `run`, so a crafted title or description cannot inject shell commands. The HTML comment check is textual: a literal `<!--` fails even inside a code span, so write "HTML comment" in prose.

Dependabot PRs, identified by the PR author (`github.event.pull_request.user.login == 'dependabot[bot]'`) and never by the title or the branch, are checked differently: the title gets the Conventional Commits format, emoji and AI attribution checks but not the 72-character limit, and the description is not checked, because it is third-party release notes that never reach `main` (see [Dependabot](#dependabot)).

## Nightly

`nightly.yml` runs the checks that are too slow for a PR. It is not a required check: a red nightly run does not block merges, so read its result.

| Job | What it does |
|---|---|
| `server-mutation` | JDK 25 Temurin, `./gradlew pitest` in `server/`: PIT on `app.beverageinventory.domain` and its tests. Uploads `server/build/reports/pitest/` as the `server-pitest-report` artifact (kept 30 days), also when PIT fails. The mutation score is `[measured]`: there is no threshold, so the job fails only when PIT itself fails |
| `android-mutation` | JDK 25 Temurin, `./gradlew :core:domain:pitest` in `android/`: PIT on `:core:domain` and its tests. Uploads `android/core/domain/build/reports/pitest/` as the `android-pitest-report` artifact (kept 30 days). `[measured]`, like `server-mutation` |

The Maestro smoke flow (`android/maestro/`) is not in CI: a nightly emulator job never passed on the hosted runners, and issue #25 lists what was tried. Run it locally before a release.

LANDMINE: PIT must never target `@QuarkusTest` classes; Quarkus restarts for every mutant and the job would run for hours. The targets are set in `server/build.gradle.kts`.

## Pinned versions

- Every action is pinned to a commit SHA, with the release tag in a comment. Dependabot updates both.
- `gradle/actions/setup-gradle` validates the Gradle wrapper checksums. Its cache is disabled (`cache-disabled: true`): the Gradle home is cached with `actions/cache`, one cache per module (see [Gradle cache and network retries](#gradle-cache-and-network-retries)). Its default `enhanced` cache provider is proprietary, and its `basic` provider caused #16.
- ShellCheck, actionlint and Betterleaks are downloaded from their GitHub releases and checked against a SHA-256 checksum written in the workflow. A mismatch fails the job before the binary runs. The ShellCheck version is set once, at the workflow level, and shared by the `shellcheck` and `actionlint` jobs.

LANDMINE: change a tool version and its checksum together, in the same commit. Take the checksum from the release (`checksums.txt` for Betterleaks, `actionlint_<version>_checksums.txt` for actionlint, the asset digest for ShellCheck). Betterleaks must stay on 1.x: 2.x drops `--log-opts` and `.gitleaksignore` (see `.gitleaks.toml`).

LANDMINE: actionlint silently skips its ShellCheck rule when it cannot run the binary. The `actionlint` job resolves the pinned ShellCheck first, so a missing binary fails the step instead.

## Gradle cache and network retries

The `server` and `android` jobs, and the nightly jobs, restore the Gradle home (`~/.gradle/caches` and `~/.gradle/wrapper`) with `actions/cache/restore`:

| Module | Key | Fallback (`restore-keys`) |
|---|---|---|
| `server` | `gradle-server-<os>-<hash>` of `server/gradle/wrapper/gradle-wrapper.properties`, `server/gradle.properties`, `server/gradle/libs.versions.toml`, `server/*.gradle.kts` | newest `gradle-server-<os>-` |
| `android` | `gradle-android-<os>-<hash>` of `android/gradle/wrapper/gradle-wrapper.properties`, `android/gradle.properties`, `android/gradle/libs.versions.toml`, `android/gradle/gradle-daemon-jvm.properties`, `android/**/*.gradle.kts` | newest `gradle-android-<os>-` |

Only a push to `main` saves, and only when the exact key was not restored: the job stops the Gradle daemon, removes the lock files and saves under the new key. PR runs read the caches of `main` and never write. A PR that changes a build file misses the exact key but restores the newest cache of its module, so only what changed is downloaded. `nightly.yml` restores the cache of its module and never saves.

Both modules set `systemProp.org.gradle.internal.repository.max.tentatives=6` in their `gradle.properties`. Gradle then makes up to 6 attempts for each repository request that fails with a transient error (socket errors and timeouts, HTTP 408, 429 and server errors), waiting 1 s before the second attempt and doubling the wait each time: about 31 s in all, instead of about 3 s with the default of 3 attempts.

LANDMINE: `org.gradle.internal.repository.max.tentatives` is internal and undocumented. It was read from the Gradle 9.9.3 bytecode (`ErrorHandlingModuleComponentRepository`, default 3; `org.gradle.internal.repository.initial.backoff`, default 1000 ms) and checked by experiment. Gradle ignores an unknown property name without a warning, so check that it still exists after every Gradle upgrade.

### Why: intermittent "plugin was not found" (#16)

Four jobs failed on 2026-12-01 and 2026-12-02 before compiling anything, with `Plugin [id: '...'] was not found in any of the following sources ... could not resolve plugin artifact`: `org.gradle.toolchains.foojay-resolver-convention` 1.0.0 in `android`, `io.quarkus` 4.0.1 in `server`. Rerunning the same commit passed. What the logs and experiments showed:

- **Repository.** Both plugin markers exist only on the Gradle Plugin Portal (`plugins.gradle.org`); Maven Central answers 404 for them, which is normal. So every cold build depended on the Portal. In run 46726040932 both jobs failed at the same moment on different plugins, which points at the Portal or the network, not at a plugin.
- **HTTP status or timeout.** Not in the logs, and not recoverable. Gradle 9.9.3 hides the network cause of a failed plugin resolution: a refused connection, reproduced locally through a proxy on a closed port, prints exactly the CI message, with no cause under `--stacktrace` or `--info`. After the last failed attempt Gradle disables the repository for the rest of the build and reports the plugin as not found.
- **Cache.** None of the four jobs restored a cache (`Basic caching did not find an entry to restore`). The `basic` provider of `setup-gradle` used one key for the whole repository, a hash of every Gradle file in both modules, with no fallback. Any build file change in either module emptied it for both jobs, and the two jobs shared the key, so whichever saved first won and the other restored a Gradle home without its own plugins. In practice almost every run resolved its plugins from the Portal, with only 3 attempts within about 3 s.

The fix addresses all three: a cache per module with a fallback (most runs no longer reach the network for plugins), 6 attempts over about 31 s for the runs that still do, and one Portal dependency fewer. `foojay-resolver-convention` was removed from `android/settings.gradle.kts`: the Android build declares no Java toolchain, CI installs JDK 25 with `setup-java`, and Gradle provisions the daemon JVM from the URLs in `android/gradle/gradle-daemon-jvm.properties` without a resolver plugin. The Android build now resolves every plugin from Google Maven and Maven Central (checked with the Plugin Portal removed and `--refresh-dependencies`). Rerunning failed jobs automatically was ruled out: it would hide the failure, not reduce it.

LANDMINE: `./gradlew updateDaemonJvm` needs a toolchain resolver plugin to write the download URLs, and fails without one. To change the daemon JVM version, add `foojay-resolver-convention` back to `android/settings.gradle.kts` in that commit, run the task, and remove the plugin again.

If the failure comes back, the cause still will not be in the log. Look at whether the job restored a cache (`Cache restored from key` in the `Restore Gradle cache` step) and at the Gradle Plugin Portal status page for the time of the run.

## Secret scan and `.gitleaksignore`

`.gitleaksignore` lists two reviewed findings: a placeholder `POSTGRES_PASSWORD` in commits `29bef4f` and `626b4b8` of `infra/.env.example`, both already in `main`. Only the `secret-scan` job needs it: it scans the whole history on every run and fails on those two findings without the file. The pre-push hook scans only the pushed commits, which never include them, so it does not need the file today; it reads it anyway, with the same flags.

LANDMINE: Betterleaks 1.x loads `.gitleaksignore` from the scanned directory even when `--gitleaks-ignore-path` points elsewhere. A scan "without the file" in a checkout that still has it applies it anyway and reports no leaks. To test whether an entry is still needed, delete the file in a throwaway clone and scan the clone.

## Dependabot

`.github/dependabot.yml` opens one grouped PR per week for each of `server/` (Gradle), `android/` (Gradle) and GitHub Actions. Titles start with `build(deps):` or `ci(deps):`. They are often longer than 72 characters, and the descriptions carry the release notes, HTML comments included.

A Dependabot PR is merged only with an explicit subject and body, so neither its title nor its release notes reach `main`:

```bash
gh pr merge <n> --squash --delete-branch \
  --subject "build(deps): bump gradle-wrapper to 9.9.3 in /server" \
  --body "Update the server Gradle wrapper from 9.9.0 to 9.9.3. https://github.com/JareddGabriell/beverage-inventory/pull/<n>"
```

The subject follows the commit rules (at most 72 characters). The body is a short summary: what was updated, from which version to which, and the PR link.

LANDMINE: the `pr-title` exemption for Dependabot (no description check, no title length check) is safe only because of `--subject` and `--body`. A plain squash merge, or the merge button with the default text, puts the long title and the release notes on `main`. The `policy` job on the push to `main` still fails on a subject over 72 characters (without the ` (#N)` suffix), but only after the merge.

## Required checks

CI reports on every PR, but a red check blocks the merge only when the `main` ruleset requires it. The ruleset requires `changes`, `server`, `android`, `policy`, `shellcheck`, `actionlint`, `secret-scan`, `compose-validate` and `pr-title`.

### `main` ruleset

`.github/rulesets/main.json` is the source of truth for the protection of `main`, in the format of the GitHub rulesets API. It allows only squash merges through a PR, requires resolved conversations, the nine checks above with the branch up to date, and a linear history, and blocks force pushes and deletion of `main`. The only bypass is the repository admin role (`actor_id` 5), and only through a PR (`bypass_mode: pull_request`), so a broken CI can still be fixed. `integration_id` 15368 is the GitHub Actions app, read from the `app.id` of this repository's check runs.

The ruleset is applied on GitHub with id `28423607`. `main.json` matches what `gh api repos/JareddGabriell/beverage-inventory/rulesets/28423607` returns, without the read-only fields (`id`, `node_id`, `created_at`, `updated_at`, `_links`, `source`, `source_type`, `current_user_can_bypass`). GitHub added `required_reviewers: []` and `require_extra_approval_for_unattributed_changes: true` to the `pull_request` rule when the ruleset was created; the file keeps both, so reapplying it does not change the applied state.

Any change to the ruleset goes through a PR that edits `main.json`. After the merge, a human reapplies it:

```bash
gh api -X PUT repos/JareddGabriell/beverage-inventory/rulesets/28423607 --input .github/rulesets/main.json
```

To check for drift, compare the applied ruleset with the file:

```bash
diff <(gh api repos/JareddGabriell/beverage-inventory/rulesets/28423607 \
  | jq -S 'del(.id, .node_id, .created_at, .updated_at, ._links, .source, .source_type, .current_user_can_bypass)') \
  <(jq -S . .github/rulesets/main.json)
```

LANDMINE: `gh api -X POST repos/JareddGabriell/beverage-inventory/rulesets --input .github/rulesets/main.json` creates a second ruleset named `main` instead of updating the first. Use only the `PUT` above. A ruleset edited in the GitHub settings page drifts from `main.json`; bring the change back through a PR.

LANDMINE: a check added to or renamed in `ci.yml` is not required until `main.json` lists it and is reapplied.

LANDMINE: `changes` must be required too. When it fails, `server` and `android` are skipped because they depend on it, and a skipped job counts as a passing required check.

## Repository settings

The merge settings of the repository are not part of the ruleset, and a human applies them:

| Setting | Value | Why |
|---|---|---|
| `allow_squash_merge` | `true` | Squash is the only merge method (the ruleset allows only `squash` too) |
| `allow_merge_commit` | `false` | No merge commits on `main` |
| `allow_rebase_merge` | `false` | No rebase merges; one commit per PR on `main` |
| `delete_branch_on_merge` | `true` | Branches are short-lived; GitHub deletes the head branch after the merge |
| `squash_merge_commit_title` | `PR_TITLE` | The PR title becomes the commit subject on `main`, which is why `pr-title` checks it against the commit rules |
| `squash_merge_commit_message` | `PR_BODY` | The PR description becomes the commit body on `main`, so the What / Why sections and the `Closes #N` line are what `git show` prints |

```bash
gh api -X PATCH repos/JareddGabriell/beverage-inventory \
  -F allow_squash_merge=true \
  -F allow_merge_commit=false \
  -F allow_rebase_merge=false \
  -F delete_branch_on_merge=true \
  -f squash_merge_commit_title=PR_TITLE \
  -f squash_merge_commit_message=PR_BODY
```

Read them back with:

```bash
gh api repos/JareddGabriell/beverage-inventory --jq '{allow_squash_merge, allow_merge_commit, allow_rebase_merge, delete_branch_on_merge, squash_merge_commit_title, squash_merge_commit_message}'
```

With `PR_BODY`, the PR description lands in `main` as written, so `pr-title` holds it to the commit message rules: no emoji, no AI attribution and no HTML comments, which GitHub hides when it renders the PR but which would end up in `git show`. The PR template has no HTML comments for the same reason: its guidance is short text that the author replaces.

## Running the same checks locally

`gh pr view` shows the Dependabot author as `app/dependabot`; pass `dependabot[bot]`, the login the workflow receives.

```bash
.githooks/run-tests.sh
.githooks/checks/commit-subject.sh --range origin/main..HEAD
.githooks/checks/no-emoji.sh --tracked
gh pr view <n> --json body --jq .body | .githooks/checks/pull-request.sh --author "<login>" --title "<title>" --body -
shellcheck .githooks/commit-msg .githooks/pre-push .githooks/*.sh .githooks/*/*.sh .claude/hooks/*.sh .claude/hooks/lib/*.sh .claude/skills/*/scripts/*.sh infra/*.sh infra/*/*.sh infra/tests/lib/*.sh
actionlint
betterleaks git --no-banner --redact --config .gitleaks.toml --gitleaks-ignore-path . .
cp -n infra/.env.example infra/.env && docker compose -f infra/docker-compose.yml config -q
infra/run-tests.sh
(cd server && ./gradlew build)
(cd android && ./gradlew assembleDebug lintDebug test assembleRelease :app:checkReleaseR8Scope :app:koverXmlReport && git status --porcelain -- app/schemas)
```
