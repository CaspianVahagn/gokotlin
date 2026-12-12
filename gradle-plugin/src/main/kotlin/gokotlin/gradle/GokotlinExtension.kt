package gokotlin.gradle

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property

/**
 * `gokotlin { ... }`: everything has a default, a user project normally configures nothing.
 *
 * The toolchain (the `gokt` compiler) comes from a repository by [version] (`com.github.CaspianVahagn.gokotlin:cli:<version>`), or, for development in a
 * checkout of the gokotlin repository, from an installed distribution ([goktHome], `./gradlew :cli:installDist`) and a checkout of the Go module `bind/` ([bindDir]).
 */
abstract class GokotlinExtension {
    /** The gokotlin release that supplies the compiler and `gokt-bind`, `vX.Y.Z`; defaults to the version of this plugin (lockstep, T24). */
    abstract val version: Property<String>

    /** An installed `gokt` distribution (`cli/build/install/gokt`): the jars in its `lib/` directory are the toolchain instead of the repository artifact. Property `gokt.home` / env `GOKT_HOME`. */
    abstract val goktHome: DirectoryProperty

    /** A checkout of the Go module `bind/`: `gokt-bind` is built from it with `go build` instead of `go install ...bind@<version>`. Property `gokt.bindDir` / env `GOKT_BIND_DIR`. */
    abstract val bindDir: DirectoryProperty

    /**
     * Compiles the requests of the native `gokt` (every `gokt*` command task, P-252c) in a warm compiler process that this Gradle daemon keeps between builds (P-49, ADR-0032);
     * false: one JVM per compile (`javaexec` of `gokotlin.cli.CompileMain`). Property `gokotlin.worker`. The programs of `goktRun` and `goktDebug` are run by the native `gokt`.
     * `-Pgokotlin.worker.maxHeap=2g` sets the heap of the process, `-Pgokotlin.worker.restartAfter=200` the number of builds after which a fresh process replaces it,
     * `-Pgokotlin.worker.idleMinutes=10` how long an unused one stays, `-Pgokotlin.worker.maxProcesses=2` how many warm processes all Gradle daemons of the user keep together
     * (machine-wide slots below `~/.gokt/workers`, `-Pgokotlin.worker.slotDir`; a task that finds none free runs in a JVM of its own, P-188).
     */
    abstract val worker: Property<Boolean>

    /**
     * The Kotlin sources of the project, default `source` of `gokt.yaml` (else `src/main/kotlin`). Do not set it in a project with a `go.mod`: `gokt` reads `gokt.yaml`, so a
     * different value here fails the gokt* tasks with a message (P-03). Modules without a `go.mod` (the repository's IDE modules) may set it.
     */
    abstract val sourceDir: DirectoryProperty

    /** The generated `go.*` stubs (a source root for the analysis); default `build/gokt/bindings`, where `gokt stubs` writes them. */
    abstract val stubsDir: DirectoryProperty

    /** Uses an existing directory of the gokotlin stdlib sources instead of extracting them from the toolchain (the gokotlin repository itself). */
    abstract val stdlibDir: DirectoryProperty

    /** Adds [stubsDir] as a source root (default true; false for the stdlib module itself). */
    abstract val addStubs: Property<Boolean>

    /** Adds the gokotlin stdlib sources as a source root, the only stdlib of the analysis (default true; false for the stdlib module itself). */
    abstract val addStdlib: Property<Boolean>

    /**
     * Registers `goktBuild`, `goktRun` and `goktDebug` for a project with a `go.mod` (default true). `goktStubs` is always there. The repository's own IDE modules turn it off:
     * `./gradlew goktRun` at the root would otherwise run the task of every module.
     */
    abstract val runTasks: Property<Boolean>

    /** The committed API surface that `goktApiDump` writes and `goktApiCheck` reads (P-82), default `api.txt` in the project directory; `goktApiCheck` is part of `check` when the file exists. */
    abstract val apiFile: RegularFileProperty

    /** `goktApiCheck` also fails when the surface only grew (default false). Option `--strict` of the task. */
    abstract val apiStrict: Property<Boolean>

    /** Where `goktExport` writes the Go module tree (default `build/gokt/module` (not `build/gokt/export`: that is the staging directory of `gokt export`); set it to a directory of a repository to commit the tree). */
    abstract val exportDir: DirectoryProperty

    /** `goktExport` writes no `//line` comments (default false). */
    abstract val exportNoLine: Property<Boolean>
}
