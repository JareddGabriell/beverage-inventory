# Testing

The strategy and the rules live in `.claude/rules/testing.md` and `.claude/rules/tdd.md`. This page lists what is set up and the command for each layer. Phase 4 adds the Android layers and Phase 5 completes this page (test pyramid, what runs where, manual checklist).

## Server

Run every command from `server/` (or add `-p server` to `./server/gradlew` from the repository root). All test classes live in `src/test/java`. The layers are selected by JUnit Platform engine and tag, not by source set.

| Layer | Tools | Where | Command | Needs Docker |
|---|---|---|---|---|
| Unit | JUnit Jupiter, AssertJ, Mockito (edges only) | any test class without the `integration` tag | `./gradlew unitTest` | no |
| Property | jqwik | `@Property` methods (jqwik engine) | `./gradlew propertyTest` | no |
| Architecture | ArchUnit | `app.beverageinventory.architecture.ArchitectureTest` (a unit test) | `./gradlew unitTest --tests '*ArchitectureTest'` | no |
| Unit + property + architecture | | | `./gradlew test` | no |
| Integration | `@QuarkusTest`, RestAssured, PostgreSQL 18 started by Dev Services through Testcontainers | classes annotated `@Tag("integration")` | `./gradlew integrationTest` | yes |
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

- Tag every `@QuarkusTest` (and `@QuarkusIntegrationTest`) class with `@Tag("integration")`. `ArchitectureTest` fails without it, because an untagged Quarkus test would run in the fast `test` task and in PIT.
- Put pure business rules under `app.beverageinventory.domain` (subpackages allowed). That package may depend only on the JDK (`ArchitectureTest`), and it is the only one PIT mutates.
- Layers are identified by package name at any depth: `..api..` (resources), `..service..`, `..repository..`, `..domain..`. `ArchitectureTest` checks that a layer is only used from the layer above it and that the top-level packages under `app.beverageinventory` have no cycles.
- Do not add `src/test/resources/junit-platform.properties`: it would shadow the one in `quarkus-junit`, which sets the Quarkus test class orderer. Pass JUnit Platform parameters as system properties in `build.gradle.kts` instead (as done for `jqwik.database`).
- Mockito is attached as a Java agent by the build, so it works on JDK 25 without the dynamic agent warning. Mock only the edges (clock, network, platform services), never the domain or the database.
- jqwik draws new random values on every run. A failing property prints its seed, and jqwik replays the failing seeds first on the next run (`build/jqwik-database`).

LANDMINE: the Quarkus Gradle plugin creates its own `integrationTest` source set (`src/integrationTest/java`) for `@QuarkusIntegrationTest`, run by its `quarkusIntTest` task. `check` does not run it, so tests placed there do not run in CI. Our `integrationTest` task runs the tagged tests in `src/test/java`.

LANDMINE: the `quarkus.jacoco.*` keys are build-time configuration. Set them in `application.properties` (`%test.` profile), not as system properties of the test task, which Quarkus ignores for them.

### Versions

The Quarkus BOM (4.0.1) manages JUnit (6.1.3), Mockito, RestAssured, Testcontainers and JaCoCo (0.8.16). The other tools are pinned in `server/gradle/libs.versions.toml`, which Dependabot updates. Each was run on JDK 25 with Quarkus 4.0.1 before it was added.

LANDMINE: jqwik and the PIT JUnit 5 plugin are built against JUnit Platform 1.x, and the Quarkus BOM forces JUnit Platform 6.x on them. They work with Quarkus 4.0.1; rerun `test`, `integrationTest` and `pitest` after every Quarkus or test-tool bump.
