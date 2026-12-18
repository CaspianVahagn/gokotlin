package gokotlin.cli

import java.util.Properties

/** The versions of this `gokt` (resource `gokt-build.properties`, written by the build, the same values the Gradle plugin and `gokt init` use). */
object BuildInfo {
    private val props: Properties by lazy {
        Properties().also { p -> BuildInfo::class.java.getResourceAsStream("/gokt-build.properties")?.use(p::load) ?: error("gokt-build.properties is missing from this gokt") }
    }

    /**
     * The Go version (`vX.Y.Z`: the tags `rt/vX.Y.Z`, `gokt/vX.Y.Z`, `go install ...@`, `gokt --version`) of a Maven version (`X.Y.Z`: JitPack, the plugin line, the jar names; a
     * release up to v0.12.0-alpha has the `v` there too) (ADR-0037, P-95). The one place of this module that derives it.
     */
    fun goVersionOf(maven: String): String = "v" + maven.removePrefix("v")

    /**
     * The Maven version that a pin names (ADR-0037, P-95): below `0.13.0-alpha` the tag is `vX.Y.Z` (`0.9.0` and `v0.9.0` both mean `v0.9.0`), from there on it has no `v`. The dry
     * versions (`-dry.N`) are never prefixed. The same rule as `mavenVersionOf` of the launcher and of the Gradle plugin.
     */
    fun mavenVersionOf(pin: String): String {
        val bare = pin.removePrefix("v")
        if (bare.contains("-dry.")) return bare
        fun nums(s: String) = s.substringBefore("-").split(".").map { it.toLongOrNull() ?: 0L }
        val a = nums(bare); val b = nums("0.13.0-alpha")
        val core = (0 until maxOf(a.size, b.size)).map { a.getOrElse(it) { 0L }.compareTo(b.getOrElse(it) { 0L }) }.firstOrNull { it != 0 } ?: 0
        val below = if (core != 0) core < 0 else if (!bare.contains("-")) false else bare.substringAfter("-").compareTo("alpha") < 0
        return if (below) "v$bare" else bare
    }

    /** The Maven version of this `gokt` (`X.Y.Z`): the identity of its toolchain (the compiler jars, the daemon, the native gokt that drives it). */
    val version: String get() = props.getProperty("version")

    /** The Go version of this `gokt` (`vX.Y.Z`): what `go install ...@` and `gokt --version` say. */
    val goVersion: String get() = goVersionOf(version)

    /** The Kotlin compiler version that this `gokt` embeds (ADR-0001). */
    val kotlin: String get() = props.getProperty("kotlin")

    /** What `gokt --version` prints. */
    val line: String get() = "gokt $goVersion (Kotlin $kotlin)"
}
