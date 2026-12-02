rootProject.name = "gokotlin-intellij-plugin"

// Standalone build (S8-09, ADR-0012): the IntelliJ Platform brings its own Kotlin/Gradle plugin needs, so it stays out of the compiler build
// (root `check` is unchanged). Run it with the root wrapper: `./gradlew -p intellij-plugin test buildPlugin`.
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}
