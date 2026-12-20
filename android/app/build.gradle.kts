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
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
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
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)

    // JVM unit tests (src/test), Robolectric included. Room and WorkManager
    // are test-only until the first database and worker of the app exist;
    // they then move to implementation and ksp.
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
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.androidx.room.testing)
    kspTest(libs.androidx.room.compiler)
    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.compiler)
    testImplementation(libs.okhttp.mockwebserver3)
    testImplementation(libs.androidx.work.runtime)
    testImplementation(libs.androidx.work.testing)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
