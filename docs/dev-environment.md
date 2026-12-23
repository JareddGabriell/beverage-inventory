# Development environment

The project is developed on two machines: a Fedora Linux workstation and a Windows 11 PC.

## Tools

| Tool | Purpose | Notes |
|---|---|---|
| Git | Version control | On Windows: `git config --global core.longpaths true` |
| GitHub CLI (`gh`) | Repository, releases and secrets | `gh auth login` |
| Android Studio | App, SDK and emulator | Ships with the JDK that the Android Gradle build uses |
| JDK 25 (Temurin) | Quarkus backend | Separate from the Android Studio JDK |
| IntelliJ IDEA | Backend | — |
| Docker | PostgreSQL and Quarkus Dev Services | On Windows, Docker Desktop (WSL2 backend) |
| DBeaver | Inspecting the database | — |
| perl | `no-emoji.sh` check | Shipped with Git for Windows and Fedora |
| jq, Python or perl | Claude Code hooks read their JSON input | The hooks probe each in turn and use the first that works. perl (shipped with Git for Windows and Fedora) is the universal fallback, so no extra install is strictly required (see the Windows notes about the `python3` alias) |
| Python 3.12 or later | Tests of the `design-references` skill scripts, run by `.githooks/run-tests.sh` (pre-push and CI) | Standard library only. `.githooks/lib/python.sh` uses the first of `python3`, `python` and `py -3` that runs and is 3.12 or later; without one, `run-tests.sh` and pre-push fail and say what they found. Shipped with Fedora; on Windows the python.org installer or `winget install Python.Python.3.13` is enough |
| Node.js and Playwright | `design-references` capture of a public URL (`capture-url.mjs`) | Optional, only when capturing a URL. Installed in a scratch directory, never in the repository; steps in the skill |
| Betterleaks 1.x | Secret scan in the pre-push hook | Optional locally (Fedora: `sudo dnf install betterleaks`). When it is missing, pre-push skips the scan. CI always runs it (`secret-scan` job) |
| Maestro 2.13.0 | Android E2E smoke flow (`android/maestro/`) | Install and run steps in `android/maestro/README.md`. Not in CI yet (#25), so run it locally before a release |
| ShellCheck | Linting the hook scripts | `shellcheck .githooks/commit-msg .githooks/pre-push .githooks/*.sh .githooks/*/*.sh .claude/hooks/*.sh .claude/hooks/lib/*.sh .claude/skills/*/scripts/*.sh` (settings in `.shellcheckrc`). CI runs it on every PR (`shellcheck` job) |

## Fedora

- **Android Studio:** the official `.tar.gz`, extracted to `~/.local/opt/android-studio`. A desktop entry in `~/.local/share/applications/android-studio.desktop` launches it through the native launcher `bin/studio`.
- **Emulator:** needs read/write access to `/dev/kvm`.
- **Repository:** `~/beverage-inventory`.

## Windows

- **Project folder:** keep it outside OneDrive, whose syncing interferes with Gradle, and outside the WSL filesystem.
- **jq for the Claude Code hooks:** Claude Code runs the hooks with Git Bash, which does not ship jq. Install it with `winget install jqlang.jq` and open a new terminal. The hooks fall back to perl (shipped with Git for Windows) when jq is absent, so jq is a convenience, not a requirement.
- LANDMINE: under Git Bash, `python3` is usually the Microsoft Store execution alias (`%LOCALAPPDATA%\Microsoft\WindowsApps\python3`). It is on PATH, so `command -v python3` succeeds, but running it only prints "Python was not found" and exits non-zero. A script that needs Python MUST call `find_python` from `.githooks/lib/python.sh` and run `"${PYTHON[@]}"`, never `python3` directly: it makes each candidate answer its version, so the alias is skipped and the next name is tried. The Claude Code hooks use it too, and fall through to perl when no Python qualifies; before they probed their backends, the alias was selected, `json_get` failed, and the fail-closed `protect-tracked-file` hook blocked every edit. So the alias can stay on, as long as a real Python answers as `python` or `py -3`.
- LANDMINE: Python on Windows writes CRLF and, by default, the ANSI code page to a pipe. `find_python` adds `-X utf8` for the encoding; a test that compares several lines of output has to strip the `\r` itself, as `styles.test.sh` does.
- **Emulator:** Docker Desktop enables Hyper-V. Turn on the "Windows Hypervisor Platform" feature so the emulator can run alongside it.

## Common setup

- **Physical device:** enable USB or wireless debugging. Open the API port in the firewall, for the private network only.
- **API address:**
  - From the emulator, the host machine is `10.0.2.2`. The dev profile allows that Host: in dev mode Quarkus 4 listens on localhost and answers 400 to any other Host (`%dev.quarkus.http.host-validation.allowed-hosts` in `application.properties`).
  - From a physical device, use the host's LAN IP. Start the server with `QUARKUS_HTTP_HOST=0.0.0.0` and add that IP to `QUARKUS_HTTP_HOST_VALIDATION_ALLOWED_HOSTS` (with `localhost,127.0.0.1,10.0.2.2`, which the variable replaces).
  - Plain HTTP is allowed only in debug builds, through `network_security_config`.
  - LANDMINE: from Android 17 (targetSdk 37), an app reaches a private address such as `10.0.2.2` or a LAN IP only with the `ACCESS_LOCAL_NETWORK` runtime permission; without it the connection times out and the login says there is no connection. The debug build declares it (`app/src/debug/AndroidManifest.xml`). Maestro grants it at launch; when you run the app by hand, grant it once after installing: `adb shell pm grant app.beverageinventory android.permission.ACCESS_LOCAL_NETWORK`.
- **Line endings:** `.gitattributes` enforces LF everywhere except `*.bat`, `*.cmd` and `*.ps1`.

## Email in dev mode

In dev mode (`./gradlew quarkusDev`) the server sends its emails, such as the manager sign-up code, to Mailpit on this machine. Mailpit keeps them and shows them in a web page; nothing leaves the machine. Start it before the server:

```bash
cd infra && docker compose --profile dev up -d mailpit
```

Compose reads `infra/.env` for the database service even when it starts only Mailpit, so copy `infra/.env.example` to `infra/.env` first if it is missing. Then read the emails at <http://localhost:8025>. If another Mailpit already holds ports 1025 and 8025, use that one, or run this one on other ports and start the server with `QUARKUS_MAILER_PORT` set to its SMTP port. The server logs neither the recipient nor the body of an email, so Mailpit is the only place to read a code in dev. Without Mailpit running, a sign-up start fails with a 500. The tests do not need it: they use the mailer's mock mailbox.

While no manager exists, the server writes the install code of the sign-up to its log once at startup, at WARN (`Manager sign-up is open. Install code: ...`). Set `MANAGER_INSTALL_CODE` to choose the code instead; it is not logged.

## Secrets

This repository is public. Never commit the keystore, `.env` files, `local.properties` or any real restaurant data. In CI, the keystore and its passwords live in GitHub Actions secrets.

## Setup order

1. Create the Android project in `android/` with the Android Studio wizard (Empty Activity, Compose, Kotlin DSL).
2. Generate the Quarkus project in `server/` at code.quarkus.io, with these extensions: REST Jackson, Hibernate ORM Panache, JDBC PostgreSQL, Flyway, SmallRye JWT and SmallRye Health.
3. Start PostgreSQL with Docker Compose and check that `/q/health` responds.
4. Add the CI workflows (done; see [ci.md](ci.md)).

## Git hooks

Run this once per clone, on each machine:

```bash
.githooks/install.sh
```

It sets `git config core.hooksPath .githooks` for this clone and lists any missing tools. The hooks call the scripts in `.githooks/checks/`, which are the same scripts CI uses:

| Hook | Runs |
|---|---|
| `commit-msg` | `commit-subject.sh --file`, `no-ai-coauthor.sh --file`, `no-emoji.sh --file` on the new message |
| `pre-push` | `.githooks/run-tests.sh`; then `commit-subject.sh`, `no-ai-coauthor.sh` and `no-emoji.sh` with `--range` on the pushed commits; `no-emoji.sh --tracked`; and Betterleaks 1.x, when it is installed |

To run the checks by hand:

```bash
.githooks/run-tests.sh                                   # tests of every check and Claude Code hook
.githooks/checks/commit-subject.sh --subject "feat(sync): add push endpoint"
.githooks/checks/commit-subject.sh --range origin/main..HEAD
.githooks/checks/no-emoji.sh --tracked
```

LANDMINE: `git commit --no-verify` and `git push --no-verify` skip the hooks. Do not use them. CI repeats the checks on every PR (see [ci.md](ci.md)).

On Windows, run the installer from Git Bash. Git runs the hooks with its bundled bash on every platform.

## Claude Code

The project settings in `.claude/settings.json` disable commit and PR attribution, allow the routine commands, and add these hooks:

- PreToolUse: blocks edits to Flyway migrations and Room schema JSON files that already exist in `origin/main`. Files on a feature branch that are not merged yet stay editable. If `origin/main` is not available locally, edits to those paths are blocked until you run `git fetch origin main`.
- Stop: when `server/src` or `android/` has uncommitted changes, runs `./gradlew test` in the module that changed (server: unit, property and architecture tests; android: `:core:domain` and the debug unit tests of `:app`, screenshot verification included) and sends failures back to Claude.

## Conventions

See [AGENTS.md](../AGENTS.md) and `.claude/rules/commits-and-prs.md`. In short: code, commits, README, docs and issues are in English, and commits follow [Conventional Commits](https://www.conventionalcommits.org/).
