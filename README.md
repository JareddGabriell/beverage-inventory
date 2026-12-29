# Beverage Inventory

Offline-first beverage inventory app for restaurants.

The manager registers suppliers and products, each with its package type and units. Staff count the whole stock with the Android app, which keeps working without a connection. From a count, the manager chooses how many packages to order, and the app sends one WhatsApp message to each supplier.

## Structure

| Folder | Contents |
|---|---|
| `android/` | Android app (Kotlin, Jetpack Compose, Navigation 3, Room, WorkManager, Hilt) |
| `server/` | API (Quarkus, Java 25, PostgreSQL, Flyway) |
| `infra/` | Docker Compose and backup scripts |
| `docs/` | Decisions, roadmap and development environment |

## Running locally

Prerequisites: Docker, JDK 25, Android Studio, and perl and Python 3.12 or later for the hooks.

### First-time setup

Point git at the versioned hooks once per clone:

```bash
.githooks/install.sh
```

This sets `core.hooksPath` to `.githooks/`. The `commit-msg` hook checks the commit subject, AI attribution and emoji. The `pre-push` hook repeats those checks on the pushed commits, scans tracked files for emoji, runs the tests of the checks and, when Betterleaks is installed, scans for secrets. See [docs/dev-environment.md](docs/dev-environment.md#git-hooks).

### API

```bash
cd server
./gradlew quarkusDev
```

In dev mode, Quarkus Dev Services starts a throwaway PostgreSQL container automatically, so Docker must be running. Once the API is up, check:

- `http://localhost:8080/api/ping`: connectivity check used by the app
- `http://localhost:8080/q/health`: health check, including the database connection

Tests: `./gradlew test` runs the unit, property and architecture tests (no Docker); `./gradlew build` adds the integration tests on a PostgreSQL started by Dev Services, the coverage report and the static analysis. See [docs/testing/README.md](docs/testing/README.md).

### Android app

Open `android/` in Android Studio and run the `app` configuration. From the emulator, the API is reachable at `http://10.0.2.2:8080`.

Two steps are easy to miss: the manager sign-up needs Mailpit running, and the app needs a permission granted once to reach the API. [Run the app end to end](docs/dev-environment.md#run-the-app-end-to-end) has every command in order, for Linux and Windows.

### Persistent database (optional)

Dev Services drops the database when the API stops. To keep data between runs, start the PostgreSQL defined in `infra/` and point the API at it: see [Persistent database in dev mode](docs/dev-environment.md#persistent-database-in-dev-mode).

## Secrets

Never commit the signing keystore, `.env` files, `local.properties` or any real restaurant data. In CI, these live in GitHub Actions secrets.

## Documentation

- [AGENTS.md](AGENTS.md): how we work, the rules and the quality bar
- [Decisions and roadmap](docs/decisions-and-roadmap.md)
- [Development environment](docs/dev-environment.md)
- [Continuous integration](docs/ci.md)
- [Testing](docs/testing/README.md)
