# beverage-inventory

Offline-first beverage inventory app for a single restaurant. The manager registers suppliers and products, each with a package type (Caixa, Fardo, Engradado or Unidade) and its units. Staff count the whole stock on Android phones, often without a connection. From a count, the manager types how many packages to order, and the app opens WhatsApp once per supplier with the text ready (a `wa.me` link, not the WhatsApp API).

Users: one manager (admin) and 4 to 6 staff. Everyone uses the same login screen, and the role decides the permissions.

Order: the manager sees each product of a count with its counted units and types the packages; the items are grouped by supplier.

This model was decided on 2026-12-29 and built in #118 to #123. `docs/decisions-and-roadmap.md` ("Whole-stock model") says what each issue changes.

Since 2026-12-30 a count is a report that its author and the manager can correct with edit records, and the orders are stored. It is being built in #133 to #137; the same document ("Report model") says what is decided and what the screens still do the old way.

## Stack

| Module | Technology |
|---|---|
| `android/` | Kotlin, Jetpack Compose, Navigation 3, Room, WorkManager, Hilt, DataStore, Retrofit and OkHttp with kotlinx.serialization. Package `app.beverageinventory`, minSdk 26 |
| `server/` | Quarkus 4.0.x, Java 25, Gradle Kotlin DSL, PostgreSQL 18, Flyway, SmallRye JWT |
| `infra/` | Docker Compose for PostgreSQL, backup scripts |
| `docs/` | Decisions, roadmap, development environment, testing |

Each module has its own Gradle wrapper. Run Gradle from the module directory (`cd server && ./gradlew test`) or with the module path (`./server/gradlew -p server test`).

## Layout

```
android/            Android app: :app and the pure Kotlin :core:domain
server/             Quarkus API
infra/              docker-compose.yml, .env.example, backup/ (backup and restore scripts), tests/
docs/               project documentation, including deployment.md (the server at the restaurant)
.claude/rules/      rules for agents and humans, one theme per file
.claude/hooks/      Claude Code hooks and their tests
.claude/agents/     subagents (android-reviewer)
.claude/skills/     skills (tdd, edge-to-edge, material3-compose, design-references)
.githooks/          git hooks; .githooks/checks/ holds the policy checks shared with CI
.github/            CI workflows, Dependabot, PR template (see docs/ci.md)
```

## How we work

- **The GitHub issue is the spec.** Acceptance criteria live in the issue body. No work starts without an issue.
- **TDD:** the spec is approved, a failing test is confirmed for the right reason, then the minimal implementation, then the refactor. A bug fix starts with a test that reproduces it.
- **Branches:** `<type>/<issue>-<slug>` from `main`, one PR per issue, squash-merged by a human. Never commit to `main`.
- **Commits and PR titles:** Conventional Commits, English, imperative, at most 72 characters (not counting the ` (#N)` that GitHub appends in a squash merge). The body explains why and ends with `Refs: #N` or `Closes: #N`.
- **No AI attribution and no emoji** in files, commits, PRs or issues.
- **Language:** everything in the repository is in English, except two kinds of user-facing text, which are in pt-BR: the Android strings, and the subjects and bodies of the server's emails in `server/src/main/java/app/beverageinventory/service/email/EmailTemplates.java` (decided in #49). Comments and names there stay in English.
- **Landmines** are marked `LANDMINE:` in comments and docs.
- Set up a clone with `.githooks/install.sh` (see `docs/dev-environment.md`).

## Rules

Each file in `.claude/rules/` uses MUST / NEVER statements. Read the ones that match the change. Claude Code loads `.claude/rules/` automatically. Rules marked "scoped" have `paths` frontmatter and load only when Claude reads or edits a file under that path. The others load in every session.

| File | Theme |
|---|---|
| `.claude/rules/offline-sync.md` | Room as source of truth, outbox, UUIDs, idempotent push, append-only counts, soft deletes, last-write-wins. The most important rule set |
| `.claude/rules/android-architecture.md` | Scoped to `android/**`. Compose, unidirectional state, `StateFlow`, Room, WorkManager, Hilt, pt-BR strings, pure `:core:domain` |
| `.claude/rules/server-architecture.md` | Scoped to `server/**`. Flyway owns the schema, immutable migrations, layers, DTOs, Bean Validation, RFC 7807 errors, JWT in the header |
| `.claude/rules/security.md` | Secrets, password hashing, tokens, personal data |
| `.claude/rules/observability.md` | Log levels, no database exception messages, public ids only |
| `.claude/rules/testing.md` | Test strategy per layer and testing rules |
| `.claude/rules/tdd.md` | The TDD loop |
| `.claude/rules/commits-and-prs.md` | Commits, branches, PRs, specs, markers |

## Skills

| Skill | Use it for |
|---|---|
| `.claude/skills/tdd/` | The TDD loop step by step, with server and Android examples |
| `.claude/skills/edge-to-edge/` | Insets, system bars, IME and edge-to-edge behavior in Compose. A modified copy of Google's `android/skills` skill (Apache-2.0); `ORIGIN.md` gives the commit and the changes |
| `.claude/skills/material3-compose/` | Visual decisions in Compose: color roles and contrast, type scale, shapes, elevation, the 4dp grid and the audit checklist. Written for this project; values checked against material3 1.5.0 (`SOURCES.md`). Brand values come from `docs/design/DESIGN.md` |
| `.claude/skills/design-references/` | Turning design references (screenshots saved in the git-ignored `design-inputs/`, or a public URL captured with Playwright) into `docs/design/references/<source>.md`, and, after the human approves those files, into `docs/design/DESIGN.md`. Scripts for color sampling, computed styles and WCAG contrast. Never changes `Theme.kt` |

Precedence for Android UI work:

1. `.claude/rules/` prevails over every skill.
2. Insets and platform behavior (system bars, IME, edge-to-edge) follow `edge-to-edge`.
3. Visual decisions (color, typography, shape, elevation, spacing) follow `material3-compose`.

The `frontend-design` plugin gives web design guidance and is disabled for this project in `.claude/settings.json` (`enabledPlugins`). The app is Jetpack Compose.

## Quality bar

Legend:

- `[gate]`: enforced automatically by a git hook, a Claude Code hook, a CI job or the GitHub ruleset. It fails and blocks.
- `[measured]`: reported automatically, but does not block.
- `[backlog]`: not enforced yet. It relies on review, or on a tool planned for a later phase (noted).

Git hooks are local and only run after `.githooks/install.sh`. `--no-verify` skips them, and Claude Code is denied that flag in `.claude/settings.json`. CI (`.github/workflows/`, see `docs/ci.md`) repeats the hook checks on every PR, so skipping the hooks only moves the failure to the PR.

LANDMINE: a red CI check blocks the merge only when the `main` ruleset lists it as a required status check. The ruleset is applied on GitHub (id 28423607, defined in `.github/rulesets/main.json`, see `docs/ci.md`); a CI job added later is only visible, not blocking, until `main.json` lists it and is reapplied.

| Rule | Status | Enforced by |
|---|---|---|
| Commit subject: Conventional Commits, allowed types, at most 72 characters, no trailing period | `[gate]` | commit-msg and pre-push hooks, and the CI `policy` job on the PR commits and on the pushes to `main`: `.githooks/checks/commit-subject.sh`. A final ` (#N)`, added by GitHub to the squash commit, is left out of the length; the format is checked on the whole subject |
| No AI co-author or attribution in commit messages | `[gate]` | commit-msg and pre-push hooks, CI `policy`: `no-ai-coauthor.sh`. Claude Code attribution disabled in `.claude/settings.json` |
| No emoji in commit messages | `[gate]` | commit-msg and pre-push hooks, CI `policy`: `no-emoji.sh --file`, `--range` |
| No emoji in tracked files and file names | `[gate]` | pre-push hook and CI `policy`: `no-emoji.sh --tracked` |
| The check scripts, Claude Code hooks and skill scripts pass their own tests | `[gate]` | pre-push hook and CI `policy`: `.githooks/run-tests.sh` (needs Python 3.12 or later, as `python3`, `python` or `py -3`) |
| Shell scripts in `.githooks/`, `.claude/hooks/`, `.claude/skills/` and `infra/` pass ShellCheck | `[gate]` | CI `shellcheck` job, ShellCheck 0.11.0 pinned by checksum, settings in `.shellcheckrc`. Every tracked `*.sh` file or file with a shell shebang under those folders is checked |
| GitHub Actions workflows pass actionlint | `[gate]` | CI `actionlint` job, actionlint 1.7.12 pinned by checksum, on every `*.yml` and `*.yaml` file in `.github/workflows/`, with the pinned ShellCheck on the `run:` scripts |
| No secrets in the repository | `[gate]` | CI `secret-scan` job: Betterleaks 1.10.1 pinned by checksum, whole history, with `.gitleaks.toml` and `.gitleaksignore` (the job fails without the ignore file; see `docs/ci.md`). pre-push runs it on the pushed commits only when Betterleaks 1.x is installed |
| PR title follows the commit rules | `[gate]` | `pr-title` workflow: `.githooks/checks/pull-request.sh` runs `commit-subject.sh --subject`, `no-emoji.sh` and `no-ai-coauthor.sh` on the title. For Dependabot PRs (author `dependabot[bot]`) it checks the format but not the 72-character limit |
| PR description (the commit body on `main`): no emoji, no AI attribution, no HTML comments | `[gate]` | `pr-title` workflow: `pull-request.sh` runs `no-emoji.sh --text`, `no-ai-coauthor.sh --text` and an HTML comment check on the description, again on every edit. Skipped for Dependabot PRs. Claude Code PR attribution is disabled |
| Dependabot PRs merged with `--subject` and `--body` | `[backlog]` | Review. The `policy` job on the push to `main` catches an invalid subject, but only after the merge. See `docs/ci.md` |
| Server build and tests pass: unit, property (jqwik) and integration tests (`@QuarkusTest` on PostgreSQL 18 through Dev Services) | `[gate]` | CI `server` job: `./gradlew build` on JDK 25, which runs `check` (`test` and `integrationTest`). Runs on PRs that change `server/**` or `ci.yml`, and on every push to `main`. Commands per layer in `docs/testing/README.md` |
| Server package boundaries and access rules: layers used only from above, `domain` depends only on the JDK, no package cycles, every `@QuarkusTest` named `*IT`, every resource method has `@RolesAllowed`, `@PermitAll` or `@Authenticated` (on the method or its class) | `[gate]` | `ArchitectureTest` (ArchUnit), part of `./gradlew test`, so of the CI `server` job and the Stop hook |
| Server static analysis: Error Prone checks at ERROR severity, PMD (`server/config/pmd/ruleset.xml`), CPD (100 tokens, main sources), SpotBugs (default confidence) | `[gate]` | CI `server` job: `./gradlew build` runs them through `check` (Error Prone inside `javac`). Error Prone warnings are printed and do not fail |
| Android build, lint and tests pass: `:core:domain` unit and property (jqwik) tests, `:app` unit tests on the JVM and Robolectric (Compose UI, Room in-memory and `MigrationTestHelper`, `work-testing`) | `[gate]` | CI `android` job: `assembleDebug lintDebug test assembleRelease`. Runs on PRs that change `android/**` or `ci.yml`, and on every push to `main`. Commands per layer in `docs/testing/README.md` |
| Android screenshots match the approved images (Roborazzi) | `[gate]` | CI `android` job and the Stop hook: `./gradlew test` verifies them, because `android/gradle.properties` sets `roborazzi.test.verify=true`. A changed or new image needs `recordRoborazziDebug` and a commit |
| R8 optimizes the whole release build, the app's own code included | `[gate]` | CI `android` job: `assembleRelease` runs R8 on every PR, and `:app:checkReleaseR8Scope` fails when no class of `app.beverageinventory` is in the R8 mapping file or none was renamed (a `packageScope` or a keep rule that leaves the app out). Whether the optimized APK runs is not checked automatically: see the Maestro row |
| `:core:domain` has no Android dependency | `[gate]` | `android/core/domain/build.gradle.kts` fails dependency resolution for any `androidx`, `com.android` or `com.google.android` group, or any module named `*-android`, on its classpaths, so compilation fails; `android.*` does not compile in a JVM module. Runs in the CI `android` job and the Stop hook |
| Exported Room schemas are committed with the code | `[gate]` | CI `android` job: fails when the build creates or changes a file under `android/app/schemas` that is not committed. A changed entity without a version bump also fails its `MigrationTestHelper` test |
| `:core:domain` uses only Java APIs available on minSdk 26 | `[backlog]` | Not checked: Android Lint skips API levels in JVM modules. Issue #23 |
| `infra/docker-compose.yml` is valid | `[gate]` | CI `compose-validate` job: `docker compose config -q` with `infra/.env.example` |
| The production stack works: `infra/.env.example` lists every variable and no secret value, the `server` service is healthy only while `/q/health` reports the database, the `backup` service writes its first dump, and the backup and restore scripts pass on a throwaway database | `[gate]` | CI `compose-validate` job: `infra/run-tests.sh` (Docker, openssl), on PRs that change `infra/**`, `server/**` or `ci.yml`, and on every push to `main`. See `docs/deployment.md` |
| Claude Code does not edit Flyway migrations merged into main | `[gate]` | PreToolUse hook: `.claude/hooks/protect-tracked-file.sh flyway` blocks files present in `origin/main`, and fails closed when `origin/main` is missing locally. Covers Write, Edit and MultiEdit only, not shell commands or humans, and is only as fresh as the last fetch |
| Claude Code does not edit Room schema JSON merged into main | `[gate]` | PreToolUse hook: `.claude/hooks/protect-tracked-file.sh room` (same criterion and limits) |
| Claude Code leaves `server/src` and `android/` compiling with unit tests green | `[gate]` | Stop hook: `.claude/hooks/stop-verify.sh` (uncommitted changes only). It runs `./gradlew test` in the module that changed: on the server the unit, property and architecture tests (no Docker), not the integration tests; on Android the tests of `:core:domain` and the debug unit tests of `:app`, screenshots included |
| Squash merge only, no direct commits to `main`, required CI checks | `[gate]` | The `main` ruleset (`.github/rulesets/main.json`, applied as id 28423607) and the repository merge settings in `docs/ci.md`. The repository admin can bypass it, through a PR only |
| Claude Code runs `gh pr merge` only after the human confirms it | `[gate]` | `.claude/settings.json` allows only the everyday `gh pr` subcommands (`view`, `create`, `checks`, `list`, `diff`, `status`, `edit`, `comment`), so any other `gh pr` form gets no allow rule. Commands with no rule only prompt in the default permission mode (auto mode decides them with its classifier), so `permissions.ask` names the merge forms explicitly, in every mode and ahead of the allow rules: `Bash(*pr merge*)` (`pr merge` anywhere in the command, including `gh -R owner/repo pr merge`), `Bash(gh pr -R *)` (the repository flag after `pr`, as in `gh pr -R owner/repo merge`) and `Bash(gh api *merge*)` (the REST merge endpoint). They also ask for other commands that match the same text. Same text-matching limits as the row below |
| Claude Code does not run any command containing `--no-verify` | `[gate]` | `permissions.deny` in `.claude/settings.json`. Rules match the command text, so other bypasses (`-n`, `-c core.hooksPath=...`, wrapper scripts) are not caught |
| No AI attribution in issues | `[backlog]` | Review |
| Branch naming `<type>/<issue>-<slug>`, `Refs: #N` in commit bodies | `[backlog]` | Review |
| English everywhere except the pt-BR Android strings and email templates | `[backlog]` | Review |
| Offline sync rules (`offline-sync.md`) | `[backlog]` | Review and `android-reviewer`. The test layers exist on both sides (server integration tests, Android in-memory Room and `work-testing`); the push of the outbox (#59) and the pull of the server's changes (#60) are covered in `data/sync` |
| Android architecture rules | `[backlog]` | Review and `android-reviewer` (advisory) |
| Server architecture rules not covered by `ArchitectureTest` (DTOs only in responses, Bean Validation, problem details, transactions on repositories) | `[backlog]` | Review |
| Flyway owns the schema (`schema-management.strategy=none` in every profile) | `[gate]` | `HibernateSchemaIT`, part of `integrationTest`, so of the CI `server` job: fails when the effective strategy in the test profile is not `none`, or when Hibernate creates the table of a test-only entity that has no migration. Not run by the Stop hook (integration tests need Docker) |
| API contract: OpenAPI generated from code and diffed in CI | `[backlog]` | Not set up. No phase of the setup brief covers it yet |
| Security and observability rules | `[backlog]` | Review |
| TDD: failing test first, bug fix starts with a reproducing test | `[backlog]` | Review (process rule) |
| Server coverage (JaCoCo) | `[measured]` | CI `server` job: merged report of every test layer, uploaded as the `server-coverage` artifact on every run. No threshold; it becomes `[gate]` only when CI enforces one |
| Server mutation score (PIT) | `[measured]` | `nightly.yml` `server-mutation` job: `./gradlew pitest` on `app.beverageinventory.domain`, report uploaded as the `server-pitest-report` artifact. No threshold; not part of the PR CI |
| Android coverage (Kover) | `[measured]` | CI `android` job: merged report of `:app` (debug) and `:core:domain`, uploaded as the `android-coverage` artifact on every run. No threshold |
| Android mutation score (PIT on `:core:domain`) | `[measured]` | `nightly.yml` `android-mutation` job: `./gradlew :core:domain:pitest`, report uploaded as the `android-pitest-report` artifact. No threshold; not part of the PR CI |
| Android E2E smoke flow (Maestro) | `[backlog]` | Runs locally only (`android/maestro/README.md`). A nightly emulator job never passed on the hosted runners; issue #25 |
