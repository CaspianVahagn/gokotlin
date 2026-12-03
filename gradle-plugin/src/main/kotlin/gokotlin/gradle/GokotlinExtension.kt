package gokotlin.gradle

import org.gradle.api.file.DirectoryProperty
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

    /** The Kotlin sources of the project, default `src/main/kotlin`. */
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
}
