# Testing

The strategy and the rules live in `.claude/rules/testing.md` and `.claude/rules/tdd.md`. This page lists what is set up and the command for each layer, for the [server](#server), the [Android app](#android) and the [infra](#infra) stack. Phase 5 completes it (test pyramid, what runs where, manual checklist).

## Server

Run every command from `server/` (or add `-p server` to `./server/gradlew` from the repository root). All test classes live in `src/test/java`. Quarkus tests are the classes named `*IT`; the other layers run the remaining classes and are selected by JUnit Platform engine.

| Layer | Tools | Where | Command | Needs Docker |
|---|---|---|---|---|
| Unit | JUnit Jupiter, AssertJ, Mockito (edges only) | any JUnit Jupiter test class not named `*IT` | `./gradlew unitTest` | no |
| Property | jqwik | `@Property` methods (jqwik engine) | `./gradlew propertyTest` | no |
| Architecture | ArchUnit | `app.beverageinventory.architecture.ArchitectureTest` (a unit test) | `./gradlew unitTest --tests '*ArchitectureTest'` | no |
| Unit + property + architecture | | | `./gradlew test` | no |
| Integration | `@QuarkusTest`, RestAssured, PostgreSQL 18 started by Dev Services through Testcontainers | classes named `*IT` | `./gradlew integrationTest` | yes |
| Coverage | JaCoCo (with `quarkus-jacoco` for `@QuarkusTest`) | merged report of `test` and `integrationTest` | `./gradlew jacocoTestReport` | yes |
| Mutation | PIT (STRONGER mutators) | `app.beverageinventory.domain` and its tests only | `./gradlew pitest` | no |
| Static analysis | Error Prone (in `javac`), PMD, CPD, SpotBugs | main and test sources (CPD: main only) | `./gradlew pmdMain pmdTest cpdCheck spotbugsMain spotbugsTest` | no |
| Everything except PIT | | | `./gradlew build` (runs `check`) | yes |

`./gradlew test` is the fast layer: no Docker, a few seconds. The Claude Code Stop hook (`.claude/hooks/stop-verify.sh`) runs it when `server/src` has uncommitted changes.

### Reports

| Report | Path under `server/build/` | In CI |
|---|---|---|
| Tests | `reports/tests/<task>/index.html` | artifact `server-reports`, when the `server` job fails |
| Coverage | `reports/jacoco/test/html/index.html` (and `jacocoTestReport.xml`) | artifact `server-coverage`, every run |
| Mutation | `reports/pitest/index.html` (and `mutations.xml`) | artifact `server-pitest-report`, every nightly run |
| PMD | `reports/pmd/main.html`, `reports/pmd/test.html` | artifact `server-reports`, when the `server` job fails |
| CPD | `reports/cpd/cpd.txt` (also printed in the failure) | artifact `server-reports`, when the `server` job fails |
| SpotBugs | `reports/spotbugs/main.html`, `reports/spotbugs/test.html` | artifact `server-reports`, when the `server` job fails |

Error Prone reports in the compiler output.

### What fails the build

`./gradlew build` and the CI `server` job fail on: a failing test in any layer, an ArchUnit violation, an Error Prone check at ERROR severity (warnings are printed only), any PMD violation of `server/config/pmd/ruleset.xml` (PMD's quickstart rule set), a CPD duplication of 100 tokens or more in the main sources, and any SpotBugs finding at the default confidence.

Coverage and mutation scores never fail the build. They are `[measured]` until a CI job enforces a threshold (see the quality bar in `AGENTS.md`).

### Conventions

- Name every `@QuarkusTest` (and `@QuarkusIntegrationTest`) class `*IT`. `ArchitectureTest` fails otherwise, because any other Quarkus test would run in the fast `test` task and in PIT.
- Put pure business rules under `app.beverageinventory.domain` (subpackages allowed). That package may depend only on the JDK (`ArchitectureTest`), and it is the only one PIT mutates.
- Layers are identified by package name at any depth: `..api..` (resources), `..service..`, `..repository..`, `..domain..`. `ArchitectureTest` checks that a layer is only used from the layer above it and that the top-level packages under `app.beverageinventory` have no cycles.
- Give every resource method an access rule: `@RolesAllowed`, `@PermitAll` or `@Authenticated`, on the method or its class. `ArchitectureTest` fails otherwise.
- To test a constraint of the schema, use `SchemaRows` (`app.beverageinventory.repository`): it inserts rows over JDBC in one transaction that is rolled back after the test, and `assertRejected` checks the SQL state and the constraint name, so a test cannot pass on another violation. Check a valid row at the boundary too, so a constraint cannot be stricter than the rule.
- To test an error response, add a test-only resource under `src/test/java` (it is served in the `*IT` tests only), as `ProblemProbeResource` does for `ProblemDetailsIT`. `CapturedLogs` collects the log lines of a request with their request id.
- To test an endpoint with a token, sign one with `TestTokens` (`app.beverageinventory.api.http`): valid, expired, from another issuer or signed with another key. It uses the key pair that smallrye-jwt generates in the test profile, which the server also verifies with. `ProblemAssertions.assertProblem` checks a problem details response and its request id.
- To test login, create users with `TestUsers` (`app.beverageinventory.api.auth`): it commits the rows, because the server reads them in its own transaction, and deletes them after the test with their refresh token families (the database allows one manager in the whole table). `AuthRequests` calls the login, refresh and logout endpoints. Use a random password and a unique username per test, so the login limit of one test does not reach another.
- To test something that depends on time in an `*IT`, inject `TestClock` (`app.beverageinventory.api.auth`), the application clock in the tests, and move it forward with `advance`. Call `reset` after the test: the application, and so the clock, is shared by every `*IT` class.
- Do not add `src/test/resources/junit-platform.properties`: it would shadow the one in `quarkus-junit`, which sets the Quarkus test class orderer. Pass JUnit Platform parameters as system properties in `build.gradle.kts` instead (as done for `jqwik.database`).
- Mockito is attached as a Java agent by the build, so it works on JDK 25 without the dynamic agent warning. Mock only the edges (clock, network, platform services), never the domain or the database.
- Property tests are random on purpose; see [Property tests](#property-tests) below.

LANDMINE: the `*IT` classes are kept out of `test`, `unitTest`, `propertyTest` and PIT by file name, before JUnit sees them. A JUnit tag is not enough: `quarkus-junit` builds the application, Dev Services included, as soon as it discovers a Quarkus test class, so a tag-filtered `test` task still needed Docker.

LANDMINE: the Quarkus Gradle plugin creates its own `integrationTest` source set (`src/integrationTest/java`) for `@QuarkusIntegrationTest`, run by its `quarkusIntTest` task. `check` does not run it, so tests placed there do not run in CI. Our `integrationTest` task runs the tagged tests in `src/test/java`.

LANDMINE: the `quarkus.jacoco.*` keys are build-time configuration. Set them in `application.properties` (`%test.` profile), not as system properties of the test task, which Quarkus ignores for them.

### Property tests

Property tests (jqwik) are the one exception to the deterministic-test rule: they draw new random values on every run, so each run explores new inputs. The decision and its rules are in `.claude/rules/testing.md`:

- Every failure prints its seed and its shrunk sample. The build sets `jqwik.reporting.onlyfailures=true` and shows standard output for `test` and `propertyTest`, so jqwik's failure report reaches the console and the CI log:

  ```text
  seed = -424569808330837592    | random seed to reproduce generated values

  Sample
  ------
    units: 589
  ```

- jqwik replays the last failing sample first on the next local run (`after-failure = SAMPLE_FIRST`, stored in `build/jqwik-database`). To reproduce a CI failure, put the printed seed on the property, `@Property(seed = "-424569808330837592")`, and remove it again before the merge.
- Every counterexample becomes a fixed case, an `@Example` method (or a plain unit test), in the same PR as the fix.
- No property test is disabled or weakened because it fails intermittently. A failure is a real bug until proven otherwise.

### Versions

The Quarkus BOM (4.0.1) manages JUnit (6.1.3), Mockito, RestAssured, Testcontainers and JaCoCo (0.8.16). The other tools are pinned in `server/gradle/libs.versions.toml`, which Dependabot updates. Each was run on JDK 25 with Quarkus 4.0.1 before it was added.

LANDMINE: jqwik and the PIT JUnit 5 plugin are built against JUnit Platform 1.x, and the Quarkus BOM forces JUnit Platform 6.x on them. They work with Quarkus 4.0.1; rerun `test`, `integrationTest` and `pitest` after every Quarkus or test-tool bump.

## Android

Run every command from `android/`. Two modules have tests:

- `:core:domain`: pure Kotlin/JVM (entities, value objects, order math, validation). Tests in `core/domain/src/test/kotlin`, on JUnit Platform (JUnit Jupiter 5.14 and jqwik).
- `:app`: Android. Tests in `app/src/test/java`, on JUnit 4, which Robolectric and the androidx test rules use. There are no instrumented tests (`src/androidTest`): Robolectric runs the Android layers on the JVM, and Maestro covers the real device.

| Layer | Tools | Where | Command | Needs |
|---|---|---|---|---|
| Unit (domain) | JUnit Jupiter, AssertK | `:core:domain` | `./gradlew :core:domain:test` | JVM |
| Property | jqwik (with `jqwik-kotlin`) | `@Property` methods in `:core:domain` | `./gradlew :core:domain:test` | JVM |
| Unit (app) | JUnit 4, kotlinx-coroutines-test (`runTest`), Turbine, MockK (edges only), AssertK | `:app` | `./gradlew :app:testDebugUnitTest` | JVM |
| Room | in-memory Room database, `MigrationTestHelper` | `:app`, Robolectric | `./gradlew :app:testDebugUnitTest` | JVM |
| WorkManager | `work-testing` (`TestListenableWorkerBuilder`, `WorkManagerTestInitHelper`, test driver for constraints) | `:app`, Robolectric | `./gradlew :app:testDebugUnitTest` | JVM |
| UI | Compose UI Test (`createComposeRule`) | `:app`, Robolectric | `./gradlew :app:testDebugUnitTest` | JVM |
| Dependency injection | Hilt testing (`@HiltAndroidTest`, `HiltAndroidRule`, `@UninstallModules` with `@BindValue`) | `:app`, Robolectric | `./gradlew :app:testDebugUnitTest` | JVM |
| HTTP client | `mockwebserver3` on localhost, called through the `Retrofit` of the Hilt graph | `:app`, Robolectric | `./gradlew :app:testDebugUnitTest` | JVM |
| Visual regression | Roborazzi (`captureRoboImage`), Robolectric native graphics | `:app`; approved images in `app/src/test/screenshots` | `./gradlew :app:verifyRoborazziDebug` | JVM |
| All of the above | | | `./gradlew test` | JVM |
| Coverage | Kover | merged report of `:app` (debug) and `:core:domain` | `./gradlew :app:koverHtmlReport` | JVM |
| Mutation | PIT (STRONGER mutators) | `:core:domain` and its tests only | `./gradlew :core:domain:pitest` | JVM |
| E2E | Maestro | `maestro/smoke.yaml` | `./gradlew installDebug && maestro test maestro/smoke.yaml` | emulator or phone, see `maestro/README.md` |
| Static analysis | Android Lint | `:app` | `./gradlew lintDebug` | JVM |

`./gradlew test` runs `:core:domain:test` and `:app:testDebugUnitTest` (AGP 9 creates unit tests for the debug build type only). It verifies the screenshots too: `gradle.properties` sets `roborazzi.test.verify=true`. The Claude Code Stop hook runs it when `android/` has uncommitted changes, and the CI `android` job runs it on every PR that changes `android/`.

The sync tests (`app/src/test/java/app/beverageinventory/data/sync/`) share the `SyncPhone` rule: the real database, session, HTTP client and sender, against a MockWebServer that can lose its answers. `SyncWorkerTest` enqueues through the production `SyncScheduler` and gives WorkManager a clock of its own, so a test checks when a retry is due without waiting for it.

### Reports

| Report | Path under `android/` | In CI |
|---|---|---|
| Tests | `app/build/reports/tests/testDebugUnitTest/index.html`, `core/domain/build/reports/tests/test/index.html` | artifact `android-reports`, when the `android` job fails |
| Screenshots | approved: `app/src/test/screenshots/`; actual and comparison images: `app/build/outputs/roborazzi/` | artifact `android-reports`, when the `android` job fails |
| Coverage | `app/build/reports/kover/html/index.html` (and `report.xml`) | artifact `android-coverage`, every run |
| Mutation | `core/domain/build/reports/pitest/index.html` (and `mutations.xml`) | artifact `android-pitest-report`, every nightly run |
| Lint | `app/build/reports/lint-results-debug.html` | artifact `android-reports`, when the `android` job fails |
| E2E | Maestro prints each step; screenshots and logs in `~/.maestro/tests/` | not in CI (#25) |

### What fails the build

The CI `android` job fails on: a failing test in any layer, a screenshot that differs from its approved image or has none, an Android Lint error, an Android dependency in `:core:domain`, and an exported Room schema that the build created or changed without it being committed. The Maestro flow runs locally only (#25).

Coverage and mutation scores never fail the build. They are `[measured]` until a CI job enforces a threshold (see the quality bar in `AGENTS.md`).

### Screenshots

A screenshot test captures a composable with `captureRoboImage()` and compares it with the approved image of the same name in `app/src/test/screenshots/`. To approve a visual change on purpose:

1. Run `./gradlew :app:recordRoborazziDebug`. It rewrites the images of the tests that ran.
2. Look at every changed image (`git diff --stat app/src/test/screenshots`, then open them), and commit the ones that are right together with the code change. The PR shows the old and new images.

A new screenshot test fails until its image is recorded and committed. Render with fixed inputs: pass `darkTheme` to `BeverageInventoryTheme` (a light and a dark variant), so the image does not depend on the system theme. The theme has no dynamic color.

LANDMINE: Robolectric draws nothing of the window of a `DropdownMenu`, so an image of the open menu shows the screen without it and approves nothing. Capture the items of the menu outside it, as `SignedInAppScreenshotTest` does, and check the opening with a UI test. Dialogs are drawn (`SignOutDialogScreenshotTest`).

### Room schemas and migrations

Room exports the schema of every database to `app/schemas/<database class>/<version>.json` when it compiles. Commit those files with the change. When an entity changes:

1. Bump the database `version`, and add a `Migration` from the previous version (never `fallbackToDestructiveMigration`).
2. Build, and commit the new `<version>.json`. Never edit a schema that is already in `main`.
3. Add a `MigrationTestHelper` test that creates the old version, inserts rows, runs the migration with `runMigrationsAndValidate` and checks the rows, in `AppDatabaseSchemaTest`, which holds the setup.

`MigrationTestHelper` reads the schemas from the assets of the debug variant (`app/build.gradle.kts`), so the migration tests run on Robolectric.

LANDMINE: pass the absolute path (`context.getDatabasePath(name).absolutePath`) to `createDatabase` and `runMigrationsAndValidate`, not the short name. It works around a bug in `androidx.sqlite`: `SupportSQLiteDriver.open` compares names with `substringAfterLast('/')`, which never matches a Windows path, so the short name fails on Windows and passes in CI. Go back to the short name once `androidx.sqlite` fixes it (#77).

LANDMINE: an entity changed without a version bump rewrites the schema of the current version. `AppDatabaseSchemaTest` then fails, because it holds the identity hash of the version, and CI fails on the uncommitted schema change. Committing the rewritten file and the new hash to silence both would break the phones that have the old schema installed.

LANDMINE: when an entity and its schema JSON go back together to an earlier state (a branch switch, or `git restore` on both), the next build can overwrite the right JSON with the schema of the build before. Room does not export a schema that already matches the tracked file, and `copyRoomSchemas` then copies its old output. `AppDatabaseSchemaTest` fails with another identity hash. Delete `app/build/intermediates/room`, restore the JSON with git and build again.

### Conventions

- `:core:domain` holds pure business rules. It never depends on Android: its build fails when a dependency in the `androidx`, `com.android` or `com.google.android` groups, or a module named `*-android` (such as `kotlinx-coroutines-android`), reaches its classpaths, and `android.*` does not compile there. Test it with plain JVM tests, which PIT mutates.
- Mock only the edges with MockK (clock, network, platform services); never the domain or Room. Use an in-memory Room database instead of a mocked DAO.
- To test the local database, open it with `inMemoryDatabase()` and build rows with the helpers in `LocalFixtures.kt` (`app.beverageinventory.data.local`). To make a write fail halfway, add a SQLite trigger that raises an error, as `OutboxWriteTest` does, instead of mocking a DAO.
- A test that runs the real `MainActivity` gets its database from the `DatabaseUnderTheScreen` rule, between the `HiltAndroidRule` and the Compose rule, and binds `room.database` with `@BindValue` (see `SharedPhoneTest`). The rule waits for the queries that still run after the activity ends, then closes the database.
- LANDMINE: never close the database of such a test in an `@After`. JUnit runs it while the activity is still open, a query of a screen then finds the database closed, and `runTest` reports it in another test, now and then (#129).
- To test a call to a protected endpoint, use `FakeAuthServer` as the dispatcher of a MockWebServer: it rotates the tokens on `/auth/refresh` and answers 401 to an old access token (see `SessionAuthenticatorTest`).
- LANDMINE: a test that writes the session twice needs Robolectric (`AndroidJUnit4`). In a plain JVM test the API level is 0, so DataStore replaces its file with `File.renameTo`, which fails on Windows when the file exists and passes in CI.
- Use `runTest` for coroutines and Turbine for `Flow` (`flow.test { awaitItem() }`).
- Robolectric runs on the `targetSdk` (Android 17, API 37). `testOptions.unitTests.isIncludeAndroidResources` is on, so resources and assets resolve as on a device.
- A Hilt test uses `@HiltAndroidTest` with `@Config(application = HiltTestApplication::class)`, and the `HiltAndroidRule` as the first rule (`order = 0`). To replace a binding, uninstall its module with `@UninstallModules` and give the test value with `@BindValue` (see `SignOutFlowTest`). Other Robolectric tests run the real `BeverageInventoryApplication`, so the production graph.
- Get a ViewModel the way a screen does: `hiltViewModel()` inside a Navigation 3 entry of `AppNavDisplay`, which scopes it to the entry.
- Property tests follow the same rules as on the server ([Property tests](#property-tests)): `:core:domain` sets `jqwik.database` and shows standard output, so a failing property prints its seed and shrunk sample.

LANDMINE: the unit tests run on the debug variant only (AGP 9 creates unit tests for the tested build type). Release-only configuration is checked some other way: `NetworkSecurityConfigTest` reads the main sources that `src/debug` overrides, and `app/build.gradle.kts` fails the build when the release server URL is not HTTPS. R8 runs on release only: `./gradlew assembleRelease :app:checkReleaseR8Scope` (part of the CI `android` job) proves that R8 accepts the build and processes the app's own classes, not that the optimized APK runs. A class R8 removed or renamed by mistake crashes only the release APK, so run it on an emulator (and the Maestro flow) before a release.

LANDMINE: KSP incremental processing is off (`ksp.incremental=false` in `gradle.properties`). With it on, any change to `app/src/main` made `kspDebugUnitTestKotlin` fail with "Number of loaded files in snapshots differs".

LANDMINE: `:core:domain` compiles against the JDK, so it can call a Java API that Android 8 (minSdk 26) lacks, and only the phone would fail. Android Lint does not check API levels in JVM modules. Until #23 adds a check, keep to Java APIs available on API 26 (or backported by D8).

### Versions

Every tool is pinned in `android/gradle/libs.versions.toml`, which Dependabot updates, and was run with AGP 9.5.3, Kotlin 2.4.21, Gradle 9.9.3 and compileSdk 37.1 before it was added.

LANDMINE: jqwik 1.10.2 is built against JUnit Platform 1.14, so `:core:domain` uses JUnit Jupiter 5.14, not 6. Move to JUnit 6 only with a jqwik release built for it.

## Infra

`infra/run-tests.sh` runs the tests of the production stack (#70), from any directory. They are shell tests (`infra/tests/*.test.sh`) on the helpers of `.githooks/lib/testlib.sh`, and every one but the first needs Docker and openssl. They start containers under their own Compose project names, with generated secrets and no published port, and remove them at the end, so they run beside any other stack.

| Test | What it proves |
|---|---|
| `env-example.test.sh` | `infra/.env.example` lists every variable of the server and the backups, and every variable that `docker-compose.yml` reads, with no value except a few non-secret defaults |
| `server-health.test.sh` | The `server` service is healthy with the database up, unhealthy once the database stops, healthy again when it is back. It builds `server/Dockerfile` |
| `backup-service.test.sh` | The `backup` service writes its first dump to `BACKUP_DIR` at startup, and writes nothing when `BACKUP_DIR` is missing |
| `backup.test.sh` | `backup.sh` on a throwaway database: the marker of the second medium, the dump, retention by count, nothing deleted after a failure, `--if-due` |
| `restore.test.sh` | `restore.sh` on a throwaway database: a dump brings the data back and the replaced database is kept; a missing or broken file, or an open session, leaves the database as it was |

CI runs them in the `compose-validate` job (`docs/ci.md`).

LANDMINE: never leave a process in the background of a `postgres` container in a test. Postgres is PID 1 there, adopts the orphan and restarts every session when it exits (`infra/tests/lib/throwaway-db.sh`).
