rootProject.name = "sample"

// TestKit fixture of the gokotlin Gradle plugin (S8-06): GokotlinPluginTest copies this directory to a temporary one and fills the @...@ tokens.
pluginManagement {
    includeBuild("@PLUGIN_BUILD@")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}
