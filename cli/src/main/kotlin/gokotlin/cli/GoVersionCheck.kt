package gokotlin.cli

import gokotlin.driver.BindException
import gokotlin.driver.BindingCache

/**
 * The supported Go range (P-50, ADR-0034): the two newest Go minors, [MIN_MINOR] up. `gokt build` stops with a clear message on an older `go`
 * instead of a compile error in the generated code or in `rt`. A newer minor is accepted (the matrix names the tested ones, docs/ci.md).
 */
object GoVersionCheck {
    const val MIN_MINOR = 26

    /** The minor of `go1.26.11`, `go1.27rc1`, `go1.27.2-X:nodwarf5` (26, 27, 27); null when the string is not a Go 1 version. */
    fun minor(version: String): Int? {
        val m = Regex("""^go1\.(\d+)""").find(version.trim()) ?: return null
        return m.groupValues[1].toIntOrNull()
    }

    /** The error text for [version] (`go env GOVERSION`), or null when it is supported or cannot be read (a development `devel` toolchain is let through). */
    fun problem(version: String): String? {
        val minor = minor(version) ?: return null
        return if (minor < MIN_MINOR) "Go 1.$MIN_MINOR or newer required (found ${version.trim()}); install it from https://go.dev/dl/ and make sure it is first on PATH" else null
    }

    /** [problem] of the `go` on PATH; null when Go cannot be run (the build reports that itself). */
    fun probe(env: Map<String, String>, version: () -> String = { BindingCache.goToolchainVersion(env) }): String? =
        try { problem(version()) } catch (e: BindException) { null }
}
