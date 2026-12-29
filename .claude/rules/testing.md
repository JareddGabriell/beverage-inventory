# Testing

## Strategy

| Layer | Server | Android |
|---|---|---|
| Unit | JUnit + AssertJ | JUnit + coroutines-test + Turbine + MockK + AssertK |
| Property | jqwik (package rules, idempotency) | jqwik on `:core:domain` |
| Integration | `@QuarkusTest` + RestAssured + Testcontainers (real PostgreSQL) | Room in-memory + `MigrationTestHelper`, `work-testing` |
| Architecture | ArchUnit (package boundaries, no cycles) | n/a |
| UI | n/a | Compose UI Test on Robolectric |
| Visual regression | n/a | Roborazzi |
| Contract | OpenAPI generated from code, diffed in CI | Consumes the same contract |
| E2E | n/a | Maestro on an emulator or a real phone |
| Mutation | PIT on domain classes | PIT on `:core:domain` |
| Coverage | JaCoCo (report only) | Kover (report only) |
| Static analysis | Error Prone, PMD, CPD, SpotBugs | Android Lint |

The server layers (Phase 3) and the Android layers (Phase 4) are set up, except the contract test, which is not set up yet. `docs/testing/README.md` lists the command for each layer. The quality bar in `AGENTS.md` shows what actually runs today.

## Rules

- Tests are written with AI assistance, and a human reviews every test. Mutation testing is the objective check that a test catches regressions. A mutant that survives in reviewed code is a finding.
- NEVER mock PostgreSQL to test SQL, migrations or sync. Use Testcontainers through Quarkus Dev Services.
- NEVER mock the domain itself. Mock only the edges: clock, network and platform services.
- MUST name every `@QuarkusTest` and `@QuarkusIntegrationTest` class `*IT`, so it runs in `integrationTest` and stays out of the fast `test` task and of PIT. The build selects these classes by file name, because `quarkus-junit` starts the application (and Dev Services, so Docker) as soon as it discovers a Quarkus test class, even one a JUnit tag would then skip. `ArchitectureTest` enforces the name.
- MUST put pure server business rules under `app.beverageinventory.domain`. It may depend only on the JDK, and it is the package PIT mutates.
- NEVER add `server/src/test/resources/junit-platform.properties`. It shadows the one in `quarkus-junit`, which sets the Quarkus test class orderer; pass JUnit Platform parameters as system properties in `build.gradle.kts`.
- MUST keep tests deterministic: inject the clock, use no real network, no `Thread.sleep` or `delay` to wait, and no dependence on test order.
- MUST use `runTest` and test dispatchers for coroutines, and Turbine for `Flow`.
- NEVER disable a flaky test without an open issue linked in the skip annotation. Fix the cause.
- NEVER write a test without a real assertion. A test that only checks "no exception" must say so in its name and assert on the outcome.
- NEVER lower a coverage or mutation threshold to make a build pass without a justification in the PR.
- MUST pass test credentials through helper parameters, never as literals next to a key name, so the secret scanner stays useful.
- MUST cover every bug fix with a test that failed before the fix (see `tdd.md`).
- MUST run the Android layers on the JVM: Robolectric for Compose UI, Room, WorkManager and screenshots. NEVER add instrumented tests (`src/androidTest`) without a CI job that runs them; Maestro covers the real device.
- MUST look at every screenshot that `recordRoborazziDebug` changed before committing it. A recorded image is an approval, not a fix for a red test.
- NEVER commit a rewritten Room schema of a version that is already in `main` to make a build pass. Bump the version and add a `Migration` with its `MigrationTestHelper` test.

## Property tests (jqwik)

Property tests are the one exception to deterministic tests: they draw random values on every run, so each run explores new inputs.

- MUST let every failing property print its seed and its shrunk sample. The build shows jqwik's failure report on the console and in the CI log; never turn that output off.
- MUST turn every counterexample a property finds into a fixed case (`@Example`, or a plain unit test) in the same PR as the fix, so the case is checked on every run, not only when the random generator finds it again.
- NEVER disable, skip or weaken a property test because it fails intermittently. A failing property is a real bug until proven otherwise: reproduce it with the printed seed (`@Property(seed = "...")`, removed again before the merge), then fix the code or, if the property itself is wrong, fix it as its own step (see `tdd.md`).

## PIT

- MUST run PIT only on pure domain classes and their unit tests.
- LANDMINE: NEVER point PIT at `@QuarkusTest` classes. Quarkus restarts the application for every mutant, so a run takes hours.

## Thresholds

- Coverage (JaCoCo, Kover) and mutation scores start as `[measured]` once their reports exist. They become `[gate]` only when a CI job fails the build below a set threshold.
