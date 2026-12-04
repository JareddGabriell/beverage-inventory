pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
// No toolchain resolver plugin (foojay-resolver-convention was removed, #16).
// The build declares no Java toolchain, and the daemon JVM is provisioned from
// the URLs already written in gradle/gradle-daemon-jvm.properties.
// LANDMINE: ./gradlew updateDaemonJvm needs a toolchain resolver to write those
// URLs and fails without one. To change the daemon JVM version, add
// id("org.gradle.toolchains.foojay-resolver-convention") back here for that
// commit only, run updateDaemonJvm, and remove it again.
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Beverage Inventory"
include(":app")
include(":core:domain")
