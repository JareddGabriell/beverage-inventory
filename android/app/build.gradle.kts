import com.android.build.api.artifact.SingleArtifact

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.kover)
}

/**
 * The value of BuildConfig.SERVER_BASE_URL, checked when the build is
 * configured: Retrofit needs the trailing slash, and release builds use HTTPS
 * only (security.md; network_security_config also blocks cleartext outside
 * debug). The unit tests run on debug only, so this is what checks release.
 */
fun serverBaseUrl(url: String, httpsOnly: Boolean): String {
    require(url.endsWith("/")) { "The server base URL must end with /: $url" }
    require(!httpsOnly || url.startsWith("https://")) { "The server base URL must use HTTPS: $url" }
    return "\"$url\""
}

android {
    namespace = "app.beverageinventory"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "app.beverageinventory"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        // BuildConfig.SERVER_BASE_URL, the base URL of the API (with the
        // trailing slash Retrofit needs).
        debug {
            // The development machine, as the emulator sees it
            // (docs/dev-environment.md). A physical device needs the LAN IP
            // of that machine instead.
            buildConfigField("String", "SERVER_BASE_URL", serverBaseUrl("http://10.0.2.2:8080/", httpsOnly = false))
        }
        release {
            // LANDMINE: a placeholder under the reserved .invalid domain, which
            // never resolves, until the hosting decision sets the real address
            // (#71). A release build made before that reaches no server.
            buildConfigField(
                "String",
                "SERVER_BASE_URL",
                serverBaseUrl("https://api.beverage-inventory.invalid/", httpsOnly = true),
            )
            // R8 optimizes the whole app, its own code and every library (#71).
            // The libraries in use ship their keep rules; checkReleaseR8Scope
            // fails when the app's own classes fall out of the optimization.
            // LANDMINE: never bring back packageScope or a keep rule for the
            // whole app to silence a crash. A class R8 removed or renamed
            // shows up only when the release APK runs, not in the unit tests
            // (debug only): add a narrow rule to src/main/keepRules instead.
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets {
        // MigrationTestHelper reads the exported schemas from the assets.
        // The Room Gradle plugin adds them to androidTest only, and the
        // migration tests run on Robolectric, which reads the merged assets
        // of the tested variant (debug), not those of the test source set.
        // LANDMINE: so the debug APK carries the schema JSON files (a few KB).
        // The release APK does not. Do not move this to main.
        getByName("debug") {
            assets.directories.add("$projectDir/schemas")
        }
    }
    testOptions {
        unitTests {
            // Robolectric (Compose UI tests, Roborazzi, Room, WorkManager)
            // needs the merged resources, assets and manifest.
            isIncludeAndroidResources = true
        }
    }
}

// Room exports the schema of every database in this module to a tracked
// folder (android-architecture.md). MigrationTestHelper reads it back.
// LANDMINE: never edit a schema JSON once it is merged; bump the database
// version and add a Migration instead. A Claude Code hook blocks edits to
// schemas that exist in origin/main.
room {
    schemaDirectory("$projectDir/schemas")
}

// LANDMINE: the debug assets (sourceSets above) read app/schemas, which
// copyRoomSchemas rewrites after KSP runs. Without this ordering,
// mergeDebugAssets could copy the schemas of the previous build, and the
// migration tests would validate against a stale file until the next run.
tasks.matching { it.name == "mergeDebugAssets" }.configureEach {
    dependsOn("copyRoomSchemas")
}

// Screenshot tests (Roborazzi). The approved images are tracked in
// src/test/screenshots. gradle.properties sets roborazzi.test.verify=true, so
// ./gradlew test (and testDebugUnitTest) fails on a visual change that was
// not approved. Approve one with ./gradlew recordRoborazziDebug and commit
// the new image (docs/testing/README.md).
roborazzi {
    outputDir = file("src/test/screenshots")
}

// LANDMINE: NetworkSecurityConfigTest reads source files that are not part of
// the debug variant (the main config, which src/debug overrides, the manifest
// and any src/release override). Gradle does not see them as test inputs, so
// without this a change to them left the test task up to date and its old,
// green result in place.
tasks.withType<Test>().configureEach {
    inputs.files(
        fileTree("src/main") { include("AndroidManifest.xml", "res/xml/**") },
        fileTree("src/release"),
    ).withPropertyName("networkSecurityConfigSources").withPathSensitivity(PathSensitivity.RELATIVE)
}

// LANDMINE: Robolectric keeps one sandbox, with its own copy of the Android
// classes, for each API level that @Config(sdk) names, and all the tests run
// in one JVM. Six levels hold more than 400 MB, and Gradle gives a test JVM
// 512 MB: the CI job did not fail, it stalled on garbage collection. Measure
// the heap again before testing on many more levels.
tasks.withType<Test>().configureEach {
    maxHeapSize = "1536m"
}

/**
 * Fails when R8 left the app's own classes out of the optimization: none of
 * them is in the mapping file, as with a packageScope that leaves the app out,
 * or none was renamed, as with a keep rule that keeps the whole app.
 */
abstract class CheckR8ScopeTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mappingFile: RegularFileProperty

    @get:Input
    abstract val appPackage: Property<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val prefix = appPackage.get() + "."
        // A class line of mapping.txt: "original.Name -> renamed.Name:".
        // Member lines are indented, comments start with #. Classes that R8
        // synthesizes itself ($$ExternalSynthetic) get a new name even when a
        // keep rule keeps the whole app, so they do not count.
        val classes = mappingFile.get().asFile.useLines { lines ->
            lines.filter { it.startsWith(prefix) && it.endsWith(":") && "\$\$ExternalSynthetic" !in it }
                .map { it.removeSuffix(":").split(" -> ") }
                .toList()
        }
        val renamed = classes.count { it.size == 2 && it[0] != it[1] }
        if (classes.isEmpty() || renamed == 0) {
            throw GradleException(
                "R8 left the classes of $prefix out of the optimization: ${classes.size} in the " +
                    "mapping file, $renamed renamed. Check the optimization block and the keep rules.",
            )
        }
        report.get().asFile.writeText("${classes.size} classes of $prefix in the R8 mapping, $renamed renamed\n")
    }
}

// The CI android job runs checkReleaseR8Scope after assembleRelease (#71).
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        tasks.register<CheckR8ScopeTask>("check${variant.name.replaceFirstChar { it.uppercase() }}R8Scope") {
            mappingFile.set(variant.artifacts.get(SingleArtifact.OBFUSCATION_MAPPING_FILE))
            appPackage.set(variant.namespace)
            report.set(layout.buildDirectory.file("reports/r8-scope/${variant.name}.txt"))
        }
    }
}

// Coverage (Kover): report only, no threshold ([measured] in AGENTS.md).
// :app:koverXmlReport and :app:koverHtmlReport merge the unit tests of :app
// (debug) and :core:domain into build/reports/kover/.
dependencies {
    kover(project(":core:domain"))
}

dependencies {
    implementation(project(":core:domain"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime)

    // JVM unit tests (src/test), Robolectric included.
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)
    testImplementation(libs.assertk)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.compiler)
    testImplementation(libs.okhttp.mockwebserver3)
    testImplementation(libs.androidx.work.testing)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
