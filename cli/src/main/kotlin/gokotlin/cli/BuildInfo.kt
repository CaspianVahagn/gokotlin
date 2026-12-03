package gokotlin.cli

import java.util.Properties

/** The versions of this `gokt` (resource `gokt-build.properties`, written by the build, the same values the Gradle plugin and `gokt init` use). */
object BuildInfo {
    private val props: Properties by lazy {
        Properties().also { p -> BuildInfo::class.java.getResourceAsStream("/gokt-build.properties")?.use(p::load) ?: error("gokt-build.properties is missing from this gokt") }
    }

    /** The release version of this `gokt` (`vX.Y.Z`). */
    val version: String get() = props.getProperty("version")

    /** The Kotlin compiler version that this `gokt` embeds (ADR-0001). */
    val kotlin: String get() = props.getProperty("kotlin")

    /** What `gokt --version` prints. */
    val line: String get() = "gokt $version (Kotlin $kotlin)"
}
