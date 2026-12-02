# Testing

The strategy and the rules live in `.claude/rules/testing.md` and `.claude/rules/tdd.md`. This page lists what is set up and the command for each layer. Phase 4 adds the Android layers and Phase 5 completes this page (test pyramid, what runs where, manual checklist).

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
