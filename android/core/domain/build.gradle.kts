// :core:domain is pure Kotlin/JVM (android-architecture.md): entities, value
// objects, the suggested-order calculation and validation rules. It has no
// Android dependency, so it is unit-tested, property-tested and
// mutation-tested on the plain JVM.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kover)
    alias(libs.plugins.pitest)
}

// Same bytecode level as :app (compileOptions in app/build.gradle.kts).
java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

// Barrier: no Android dependency, direct or transitive, on the classpaths of
// this module's code (main and test): no module in an Android group, and no
// module named *-android (the Android flavour of a JVM library, such as
// kotlinx-coroutines-android). Resolving one of them fails, so
// compileKotlin and test fail before anything else. The android.* platform
// classes cannot be imported at all: android.jar is not on a JVM classpath.
// LANDMINE: only the code classpaths below. Tool configurations, such as
// androidLintTool (com.android.tools.lint), legitimately resolve Android
// groups.
val androidGroups = Regex("""^(androidx|com\.android|com\.google\.android)(\..*)?$""")
val codeClasspaths = setOf("compileClasspath", "runtimeClasspath", "testCompileClasspath", "testRuntimeClasspath")
configurations.matching { it.name in codeClasspaths }.configureEach {
    resolutionStrategy.eachDependency {
        if (androidGroups.matches(requested.group) || requested.name.endsWith("-android")) {
            throw GradleException(
                ":core:domain must stay pure Kotlin/JVM (android-architecture.md), " +
                    "but it depends on ${requested.group}:${requested.name}. " +
                    "Put Android code in :app.",
            )
        }
    }
}

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.jqwik)
    testImplementation(libs.jqwik.kotlin)
    testImplementation(libs.assertk)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val jqwikDatabase = layout.buildDirectory.file("jqwik-database").get().asFile.absolutePath

tasks.test {
    // JUnit Jupiter runs the unit tests, jqwik the properties.
    useJUnitPlatform()
    // As in server/build.gradle.kts (testing.md): jqwik replays the seeds of
    // failing properties from this file first, and prints its report (seed,
    // original and shrunk sample) to standard output, only for failures. The
    // standard output is shown so that report reaches the console and CI log.
    systemProperty("jqwik.database", jqwikDatabase)
    systemProperty("jqwik.reporting.onlyfailures", "true")
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}

// Mutation testing (PIT) on the domain classes and their unit and property
// tests. It runs in the nightly workflow, not in the PR CI. Report only, no
// threshold ([measured] in AGENTS.md): build/reports/pitest/.
pitest {
    pitestVersion = libs.versions.pitest.core.get()
    junit5PluginVersion = libs.versions.pitest.junit5.get()
    targetClasses = setOf("app.beverageinventory.domain.*")
    targetTests = setOf("app.beverageinventory.domain.*")
    // Kotlin inserts null checks (Intrinsics) that no test can kill; mutating
    // calls to them only adds noise to the report.
    avoidCallsTo = setOf("kotlin.jvm.internal")
    outputFormats = setOf("HTML", "XML")
    timestampedReports = false
    exportLineCoverage = true
    mutators = setOf("STRONGER")
    // The minion JVMs do not inherit the system properties of the test task.
    jvmArgs = listOf(
        "-Djqwik.database=$jqwikDatabase",
        "-Djqwik.reporting.onlyfailures=true",
    )
}
