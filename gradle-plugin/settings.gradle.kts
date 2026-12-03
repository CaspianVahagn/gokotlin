rootProject.name = "gradle-plugin"

// The gokotlin Gradle plugin (S8-06) is its own build, like intellij-plugin/: the repository build includes it (`pluginManagement { includeBuild }`),
// a user project does the same or resolves it from a repository (docs/release.md). Test it with `./gradlew -p gradle-plugin check`.
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
    // the Kotlin version is pinned once, for the compiler and for this plugin (ADR-0001)
    versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
}
