plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.kover)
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
        release {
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
    testImplementation(libs.androidx.work.runtime)
    testImplementation(libs.androidx.work.testing)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
