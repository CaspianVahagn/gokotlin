package gokotlin.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.work.DisableCachingByDefault
import org.gradle.process.ExecOperations
import gokotlin.driver.OutputFiles
import java.io.File
import javax.inject.Inject

/** A tool that a task needs is missing: the message says what to install (Go and Delve are looked up on PATH, never downloaded). */
/**
 * The Go version (`vX.Y.Z`: the tags `rt/vX.Y.Z`, `bind/vX.Y.Z`, `gokt/vX.Y.Z`, what `go install ...@` takes) of a Maven version (the plugin version: `X.Y.Z`, what JitPack serves; the
 * releases up to v0.12.0-alpha have the `v` there too) (ADR-0037, P-95).
 */
internal fun goModuleVersionOf(maven: String): String = "v" + maven.removePrefix("v")

/**
 * The Maven version (JitPack coordinates) that a version names (ADR-0037, P-95): below `0.13.0-alpha` the tag is `vX.Y.Z` (`0.9.0` and `v0.9.0` both mean `v0.9.0`), from there on
 * it has no `v`. SemVer precedence; the dry versions (`-dry.N`, published to a local repository as written) are never prefixed. The same rule as `mavenVersionOf` of the launcher.
 */
internal fun mavenVersionOf(version: String): String {
    val bare = version.removePrefix("v")
    if (bare.contains("-dry.")) return bare
    fun nums(s: String) = s.substringBefore("-").split(".").map { it.toLongOrNull() ?: 0L }
    val a = nums(bare); val b = nums("0.13.0-alpha")
    val core = (0 until maxOf(a.size, b.size)).map { (a.getOrElse(it) { 0L }).compareTo(b.getOrElse(it) { 0L }) }.firstOrNull { it != 0 } ?: 0
    // the same numbers: `0.13.0-alpha` is the first release, a pre-release of 0.13.0 that sorts below `alpha` ("a" ...) is below it, the plain 0.13.0 above
    val below = if (core != 0) core < 0 else if (!bare.contains("-")) false else bare.substringAfter("-").compareTo("alpha") < 0
    return if (below) "v$bare" else bare
}

internal fun requireOnPath(tool: String, hint: String): File {
    val path = System.getenv("PATH").orEmpty().split(File.pathSeparator).filter { it.isNotBlank() }
    path.map { File(it, tool) }.firstOrNull { it.isFile && it.canExecute() }?.let { return it }
    throw GradleException("gokotlin: '$tool' was not found on PATH. $hint")
}

internal const val GO_HINT = "Install Go 1.26 or newer (https://go.dev/dl/ or `mise use go@1.26`) and make sure the Gradle process sees it (start Gradle or the IDE from a shell that has it on PATH)."
internal const val DLV_HINT = "Install Delve (`go install github.com/go-delve/delve/cmd/dlv@latest` or `mise use dlv`) and make sure the Gradle process sees it."

/**
 * `gokt-bind`: built from a checkout of `bind/` with `go build`, else installed from the Go module `github.com/CaspianVahagn/gokotlin/bind` at the plugin version
 * (the Go proxy, tags `bind/vX.Y.Z`). The binary is kept in `build/gokt/bin`; the task is up to date while the version / the bind sources are unchanged.
 * With [subPackage] `cmd/gokt-api` it builds `gokt-api` (P-43, P-82) the same way, next to `gokt-bind`.
 */
@DisableCachingByDefault(because = "runs the Go toolchain; the result depends on the machine")
abstract class GoktBindTask : DefaultTask() {
    @get:Input abstract val version: Property<String>
    /** The package of the `bind` module that is built: empty for `gokt-bind`, `cmd/gokt-api` for `gokt-api`. */
    @get:Input abstract val subPackage: Property<String>
    @get:Optional @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val bindDir: DirectoryProperty
    @get:OutputFile abstract val binary: RegularFileProperty
    @get:Inject abstract val exec: ExecOperations

    @TaskAction
    fun build() {
        requireOnPath("go", GO_HINT)
        val out = binary.get().asFile
        out.parentFile.mkdirs()
        val sub = subPackage.getOrElse("").trim('/')
        val name = if (sub.isEmpty()) "gokt-bind" else sub.substringAfterLast('/')
        if (bindDir.isPresent) {
            // P-759: no VCS stamp, so that the binary (and the binder identity of the binding cache) does not follow the git state of the checkout
            run(bindDir.get().asFile, emptyMap(), listOf("go", "build", "-buildvcs=false", "-o", out.absolutePath, if (sub.isEmpty()) "." else "./$sub"), "cannot build $name in ${bindDir.get().asFile}")
        } else {
            val tmp = temporaryDir.resolve("bin").also { it.deleteRecursively(); it.mkdirs() }
            run(temporaryDir, mapOf("GOBIN" to tmp.absolutePath), listOf("go", "install", "github.com/CaspianVahagn/gokotlin/bind${if (sub.isEmpty()) "" else "/$sub"}@${goModuleVersionOf(version.get())}"),
                "cannot install $name ${version.get()} (is the Go module github.com/CaspianVahagn/gokotlin/bind tagged bind/${goModuleVersionOf(version.get())} and reachable through GOPROXY?)")
            val installed = tmp.listFiles()?.singleOrNull() ?: throw GradleException("gokotlin: go install produced no binary in $tmp")
            installed.copyTo(out, overwrite = true)
            out.setExecutable(true)
        }
    }

    private fun run(dir: File, env: Map<String, String>, cmd: List<String>, failure: String) {
        val log = java.io.ByteArrayOutputStream()
        val r = exec.exec { spec ->
            spec.workingDir = dir
            spec.commandLine(cmd)
            spec.environment("GOWORK", "off")
            spec.environment("GOTOOLCHAIN", "local")
            env.forEach { (k, v) -> spec.environment(k, v) }
            spec.standardOutput = log; spec.errorOutput = log; spec.isIgnoreExitValue = true
        }
        if (r.exitValue != 0) throw GradleException("gokotlin: $failure:\n$log")
    }
}

/**
 * The native `gokt` (P-252c, ADR-0033): every `gokt*` command task runs it, and it compiles through this build's toolchain ([GoktCommandTask]). Built from a checkout
 * ([checkout], the directory with `gokt/go.mod` and the `go.work` that resolves `rt`) with `go build ./gokt`, else installed with `go install
 * github.com/CaspianVahagn/gokotlin/gokt@<version>` (tag `gokt/vX.Y.Z`): first from the Go module cache alone (the cache as a `file://` proxy, offline from a warm cache;
 * not `GOPROXY=off`, which refuses the deprecation lookup of `go install m@v` even for a cached module), then through the proxy of the environment. Kept in `build/gokt/bin/gokt`; up to date while the version / the checkout's sources are unchanged. `GOKT_NATIVE` names a binary instead
 * (the task then does nothing).
 */
@DisableCachingByDefault(because = "runs the Go toolchain; the result depends on the machine")
abstract class GoktNativeTask : DefaultTask() {
    @get:Input abstract val version: Property<String>
    @get:Internal abstract val checkout: DirectoryProperty
    /** The Go sources of the checkout's `gokt/` and `rt/` and its `go.work` (empty when installed): a changed one builds again. */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val checkoutSources: ConfigurableFileCollection
    @get:OutputFile abstract val binary: RegularFileProperty
    @get:Inject abstract val exec: ExecOperations

    @TaskAction
    fun provide() {
        requireOnPath("go", GO_HINT)
        val out = binary.get().asFile
        out.parentFile.mkdirs()
        if (checkout.isPresent) {
            // the checkout's go.work resolves rt (a GOWORK=off or GOFLAGS=-mod=mod of the caller would break that)
            val root = checkout.get().asFile
            run(root, mapOf("GOWORK" to "", "GOFLAGS" to ""), listOf("go", "build", "-o", out.absolutePath, "./gokt"))
                ?.let { throw GradleException("gokotlin: cannot build the native gokt in $root:\n$it") }
            return
        }
        val module = "$MODULE@${goModuleVersionOf(version.get())}"
        val tmp = temporaryDir.resolve("bin").also { it.deleteRecursively(); it.mkdirs() }
        val env = mapOf("GOBIN" to tmp.absolutePath, "GOWORK" to "off", "GOFLAGS" to "", "GOTOOLCHAIN" to "local")
        val cache = goEnv("GOMODCACHE")
        val offline = if (cache.isEmpty()) "no Go module cache" else run(temporaryDir, env + ("GOPROXY" to File(cache, "cache/download").toPath().toUri().toString().trimEnd('/')), listOf("go", "install", module))
        if (offline != null) {
            logger.info("gokotlin: the native gokt {} is not in the Go module cache ({}); go install through the proxy", version.get(), offline.trim())
            run(temporaryDir, env, listOf("go", "install", module))?.let {
                throw GradleException("gokotlin: cannot install the native gokt ${version.get()} (go install $module; is the Go module $MODULE tagged gokt/${goModuleVersionOf(version.get())} and reachable through GOPROXY?):\n" +
                    "from the Go module cache: ${offline.trim()}\nthrough GOPROXY: $it")
            }
        }
        val installed = tmp.listFiles()?.singleOrNull() ?: throw GradleException("gokotlin: go install produced no binary in $tmp")
        installed.copyTo(out, overwrite = true)
        out.setExecutable(true)
    }

    /** `go env <name>` of this build's environment, empty when it fails. */
    private fun goEnv(name: String): String {
        val out = java.io.ByteArrayOutputStream()
        val r = exec.exec { spec ->
            spec.commandLine("go", "env", name)
            spec.standardOutput = out; spec.errorOutput = java.io.OutputStream.nullOutputStream(); spec.isIgnoreExitValue = true
        }
        return if (r.exitValue == 0) out.toString().trim() else ""
    }

    /** Null when [cmd] worked, else its output. */
    private fun run(dir: File, env: Map<String, String>, cmd: List<String>): String? {
        val log = java.io.ByteArrayOutputStream()
        val r = exec.exec { spec ->
            spec.workingDir = dir
            spec.commandLine(cmd)
            env.forEach { (k, v) -> spec.environment(k, v) }
            spec.standardOutput = log; spec.errorOutput = log; spec.isIgnoreExitValue = true
        }
        return if (r.exitValue == 0) null else log.toString()
    }

    internal companion object {
        const val MODULE = "github.com/CaspianVahagn/gokotlin/gokt"

        /** The checkout that [bindDir] (`gokt.bindDir`, a checkout's `bind/`) belongs to, when it has the sources of the native gokt; else null. */
        fun checkoutOf(bindDir: File?): File? {
            val root = bindDir?.parentFile ?: return null
            return root.takeIf { File(it, "gokt/go.mod").isFile && File(it, "go.work").isFile }
        }
    }
}

/**
 * Extracts the gokotlin stdlib sources (`package kotlin`) that the toolchain jars carry (ADR-0001) into a directory: the analysis' only stdlib. P-188: the directory is a source
 * root of the IDE, so a file whose bytes did not change is not written again and only the files that the toolchain no longer carries are removed ([OutputFiles]); a new toolchain
 * with the same stdlib touches nothing.
 */
@DisableCachingByDefault(because = "a copy of files out of a jar")
abstract class GoktStdlibTask : DefaultTask() {
    @get:Classpath abstract val toolchain: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun extract() {
        val jars = toolchain.files.filter { it.isFile && it.extension == "jar" }
        val carriers = jars.filter { jar -> java.util.zip.ZipFile(jar).use { z -> z.getEntry("$PREFIX/index.txt") != null } }
        if (carriers.isEmpty()) throw GradleException("gokotlin: no toolchain jar carries the stdlib sources ($PREFIX/index.txt): the toolchain is ${jars.map { it.name }}")
        val out = outputDir.get().asFile.toPath()
        val written = LinkedHashSet<java.nio.file.Path>()
        for (jar in carriers) java.util.zip.ZipFile(jar).use { z ->
            for (e in z.entries().asSequence().filter { !it.isDirectory && it.name.startsWith("$PREFIX/") && it.name != "$PREFIX/index.txt" }.sortedBy { it.name }) {
                val target = out.resolve(e.name.removePrefix("$PREFIX/")).normalize()
                if (!target.startsWith(out)) throw GradleException("gokotlin: ${jar.name} has an entry outside the stdlib directory: ${e.name}")
                // the first jar that carries a file wins, as Gradle's copy of the earlier versions did not define either; the toolchain has one carrier
                if (written.add(target)) OutputFiles.write(target, z.getInputStream(e).use { it.readBytes() })
            }
        }
        OutputFiles.prune(out, written)
    }

    private companion object {
        const val PREFIX = "gokotlin-stdlib"
    }
}

/**
 * Runs one `gokt` subcommand (`bind`, `build`, `run`, `test`, `debug`, `export`, `api-*`) in the project directory. P-252c (ADR-0033): the native `gokt` ([nativeBinary],
 * task `goktNative`) runs the command (it resolves the project, binds, decides whether anything changed and runs Go). P-254 (ADR-0032): it compiles with this build's
 * toolchain ([toolchain], named in `GOKT_COMPILE_TOOLCHAIN` / `GOKT_COMPILE_CLASSPATH`) in the compiler daemon of that toolchain, one per user, which the shell, the other
 * Gradle daemons and the IDE sync share (`gokt serve`), else in a JVM of its own; the Java of this Gradle daemon is the daemon's JDK unless `GOKT_JAVA_HOME` names one.
 *
 * Inputs (P-48), everything that decides the output of `gokt build` and `gokt stubs`: the Kotlin sources, `go.mod`, `go.sum`, `gokt.yaml` (P-03), the files of the local `replace` targets of
 * `go.mod` ([replaceDigest], the same function as the build digest of `gokt build`, P-04), the sources of the `path:` dependencies ([dependencySources], P-145), the toolchain jars, the Go version, `GOFLAGS` / `GOTOOLCHAIN` / `GOPROXY` /
 * `GOKT_BIND_TRANSITIVE` / `GOKT_TAGS` / `GOKT_IDE_STUBS` (P-435), and the version and sources of `gokt-bind`. Paths are relative or by name, so another checkout of the same project has the same inputs.
 * Only [GoktBuildTask] and [GoktStubsTask] are cacheable; `run` and `debug` never are.
 */
@DisableCachingByDefault(because = "runs gokt, which runs the Go toolchain")
abstract class GoktCommandTask : DefaultTask() {
    @get:Classpath abstract val toolchain: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
    /** The files below `src/main/resources` (P-117): what `@GoEmbed` embeds. A changed, added or removed one reruns the task. */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val resources: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val goMod: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val goSum: ConfigurableFileCollection
    /** `gokt.yaml` (may be absent): the settings that the CLI reads, `bind.transitive` and `bind.extra` among them (P-03). */
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val config: ConfigurableFileCollection
    /**
     * The Kotlin sources, `go.mod`, `gokt.yaml` and `src/main/resources` (P-175) of the `path:` dependencies of `gokt.yaml` (P-145, ADR-0045): they are compiled with the project but live beside it, so a change
     * in a library reruns the task. A `module:` dependency is a version in `gokt.yaml`, which [config] covers.
     */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val dependencySources: ConfigurableFileCollection
    /** `source` of `gokt.yaml`, relative to the project: what `gokt` compiles. [sourceRoot] (the extension) must be the same directory. */
    @get:Input abstract val configSource: Property<String>
    /** The sources root relative to the project, as the generated `//line` directives spell it. */
    @get:Input abstract val sourceRoot: Property<String>
    /** [gokotlin.driver.LocalReplaces.digest] of the project: an edit of a `replace`d local module does not change `go.mod`. */
    @get:Input abstract val replaceDigest: Property<String>
    @get:Input abstract val goVersion: Property<String>
    /** `GOFLAGS`, `GOTOOLCHAIN`, `GOPROXY`, `GOKT_BIND_TRANSITIVE`, `GOKT_TAGS`, `GOKT_IDE_STUBS` as `NAME=value` lines (the environment that changes `go list` and the bindings, Q36). */
    @get:Input abstract val goEnvironment: Property<String>
    @get:Input abstract val bindVersion: Property<String>
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val bindSources: ConfigurableFileCollection
    @get:Internal abstract val bindBinary: RegularFileProperty
    /** The native `gokt` that runs the command (P-252c); its version is [bindVersion], an input already. */
    @get:Internal abstract val nativeBinary: RegularFileProperty
    @get:Internal abstract val projectRoot: DirectoryProperty
    @get:Input abstract val subcommand: Property<String>
    @get:Internal protected open val needsDelve: Boolean get() = false
    @get:Inject abstract val exec: ExecOperations
    /** Compile in the compiler daemon (P-254, default) instead of a JVM per compile; `-Pgokotlin.worker=false` or `gokotlin { worker = false }` (`GOKT_SERVE=off`). Not an input: the output is the same. */
    @get:Internal abstract val useWorker: Property<Boolean>
    /**
     * The settings of a compiler daemon that a task starts (`-Pgokotlin.worker.maxHeap`, `.idleMinutes`, `.restartAfter`; `GOKT_SERVE_HEAP`, `GOKT_SERVE_IDLE_MINUTES`,
     * `GOKT_SERVE_RESTART_AFTER` of the native `gokt`, default `2g`, 10, 200). A running daemon keeps the settings it started with.
     */
    @get:Internal abstract val workerMaxHeap: Property<String>
    @get:Internal abstract val workerRestartAfter: Property<Int>
    @get:Internal abstract val workerIdleMinutes: Property<Int>

    /** Flags after the subcommand; the program arguments (after `--`) are [programArgs]. */
    protected open fun flags(): List<String> = emptyList()
    protected open fun programArgs(): List<String> = emptyList()

    /** Environment variables of the `gokt` process beyond the ones of the build (`GOKT_API` for the api and export tasks). */
    protected open fun extraEnvironment(): Map<String, String> = emptyMap()

    /** What a task does after its `gokt` command succeeded (`goktTest` runs `go test`). One action only: Gradle runs just the most derived `@TaskAction`. */
    protected open fun afterCommand() {}

    @TaskAction
    fun execute() {
        runGokt()
        afterCommand()
    }

    /** Before the command: a task that leaves a marker as its output removes the old one, so a failure never leaves a stale "ok". */
    protected open fun beforeCommand() {}

    private fun runGokt() {
        beforeCommand()
        // the gokt classes are built for JDK 25, and the compiler daemon runs on the Java of this Gradle (below)
        if (Runtime.version().feature() < 25) throw GradleException("gokotlin: gokt needs JDK 25, but Gradle runs on JDK ${Runtime.version().feature()}. Run Gradle with a JDK 25 (org.gradle.java.home, JAVA_HOME or the IDE's Gradle JVM setting).")
        val declared = sourceRoot.get().trimEnd('/')
        if (declared != configSource.get()) {
            throw GradleException("gokotlin: `gokotlin { sourceDir }` is '$declared', but gokt.yaml says source: ${configSource.get()}. `gokt` compiles the directory of gokt.yaml, so both must agree: " +
                "remove sourceDir from the build script and set `source:` in gokt.yaml (the one home of the project settings).")
        }
        requireOnPath("go", GO_HINT)
        if (needsDelve) requireOnPath("dlv", DLV_HINT)
        val args = listOf(subcommand.get()) + flags() + programArgs().let { if (it.isEmpty()) emptyList() else listOf("--") + it }
        val env = HashMap(System.getenv())
        env["GOKT_BIND"] = bindBinary.get().asFile.absolutePath
        env.putAll(extraEnvironment())
        val jars = toolchain.files.filter { it.exists() }
        // P-254: this build's toolchain compiles, in the compiler daemon of that toolchain (started by the native gokt when none runs) or a JVM of its own
        env.remove("GOKT_COMPILE_SERVER"); env.remove("GOKT_COMPILE_TOKEN")
        env["GOKT_COMPILE_TOOLCHAIN"] = bindVersion.get()
        env["GOKT_COMPILE_CLASSPATH"] = jars.joinToString(File.pathSeparator) { it.path }
        // the gokt classes are built for JDK 25, which this Gradle runs on (checked above): the JVM that the native gokt starts, unless the user named one
        if (env["GOKT_JAVA_HOME"].isNullOrBlank()) env["GOKT_JAVA_HOME"] = System.getProperty("java.home")
        if (!useWorker.getOrElse(true)) env["GOKT_SERVE"] = "off"
        workerMaxHeap.orNull?.let { env["GOKT_SERVE_HEAP"] = it }
        workerIdleMinutes.orNull?.let { env["GOKT_SERVE_IDLE_MINUTES"] = it.toString() }
        workerRestartAfter.orNull?.let { env["GOKT_SERVE_RESTART_AFTER"] = it.toString() }
        // --info: the native gokt says which daemon compiled (`compiling in the compiler daemon (pid N, build M)`) or why a JVM of its own did
        if (logger.isInfoEnabled) env["GOKT_VERBOSE"] = "1"
        val code = exec.exec { spec ->
            spec.workingDir = projectRoot.get().asFile
            spec.commandLine(listOf(nativeBinary.get().asFile.absolutePath, "--plain") + args)
            spec.environment(env)
            spec.standardInput = System.`in`
            spec.isIgnoreExitValue = true
        }.exitValue
        if (code != 0) throw GradleException("gokotlin: gokt ${args.first()} failed with exit code $code")
    }

}

/** The `gokt-api` binary that `api-dump`, `api-check` and `export` use (`GOKT_API`, P-43, P-82). */
internal interface UsesApiTool {
    val apiBinary: RegularFileProperty
}

/**
 * `gokt api-dump` (P-43, P-82): writes the exported Go surface of the library to [apiFile] (`api.txt`). The project is built in export mode first, as the command does.
 * A function of the inputs of [GoktCommandTask]: up to date and cacheable like `goktBuild`.
 */
@CacheableTask
abstract class GoktApiDumpTask : GoktCommandTask(), UsesApiTool {
    @get:OutputFile abstract val apiFile: RegularFileProperty
    @get:Internal abstract override val apiBinary: RegularFileProperty
    override fun flags(): List<String> = listOf("--out", apiFile.get().asFile.absolutePath)
    override fun extraEnvironment(): Map<String, String> = mapOf("GOKT_API" to apiBinary.get().asFile.absolutePath)
}

/**
 * `gokt api-check` (P-43, P-82): prints the `-` / `+` lines and fails when the exported surface lost or changed something of [apiFile]; with [strict] an addition fails too. The outcome is a marker
 * file ([marker]) so that the task is up to date while the sources and `api.txt` are unchanged and passed; a failed run leaves no marker.
 */
@DisableCachingByDefault(because = "a check; its only output is a marker")
abstract class GoktApiCheckTask : GoktCommandTask(), UsesApiTool {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val apiFile: RegularFileProperty
    @get:Input @get:Option(option = "strict", description = "An addition to the surface is a failure too") abstract val strict: Property<Boolean>
    @get:OutputFile abstract val marker: RegularFileProperty
    @get:Internal abstract override val apiBinary: RegularFileProperty
    override fun flags(): List<String> = listOf("--api", apiFile.get().asFile.absolutePath) + (if (strict.getOrElse(false)) listOf("--strict") else emptyList())
    override fun extraEnvironment(): Map<String, String> = mapOf("GOKT_API" to apiBinary.get().asFile.absolutePath)
    override fun beforeCommand() { marker.get().asFile.delete() }
    override fun afterCommand() { marker.get().asFile.let { it.parentFile.mkdirs(); it.writeText("ok\n") } }
}

/**
 * `gokt export --out <exportDir>` (P-44, P-82): the library as a self-contained Go module tree. Only files an export generated are replaced or removed there, so the directory may be
 * a repository; running it twice writes the same bytes. Not cached: restoring from the cache would not remove the files of a removed package.
 */
@DisableCachingByDefault(because = "the output directory may hold files that the export does not own")
abstract class GoktExportTask : GoktCommandTask(), UsesApiTool {
    @get:OutputDirectory abstract val exportDir: DirectoryProperty
    @get:Input @get:Option(option = "no-line", description = "Write no //line comments") abstract val noLine: Property<Boolean>
    @get:Internal abstract override val apiBinary: RegularFileProperty
    override fun flags(): List<String> = listOf("--out", exportDir.get().asFile.absolutePath) + (if (noLine.getOrElse(false)) listOf("--no-line") else emptyList())
    override fun extraEnvironment(): Map<String, String> = mapOf("GOKT_API" to apiBinary.get().asFile.absolutePath)
}

/** `gokt export --check`: fails when [exportDir] is not what an export writes now (the gate "the committed Go is up to date"); a marker is its output, as with [GoktApiCheckTask]. */
@DisableCachingByDefault(because = "a check; its only output is a marker")
abstract class GoktExportCheckTask : GoktCommandTask(), UsesApiTool {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val exported: ConfigurableFileCollection
    @get:Internal abstract val exportDir: DirectoryProperty
    @get:Input @get:Option(option = "no-line", description = "Check the tree of an export without //line comments") abstract val noLine: Property<Boolean>
    @get:OutputFile abstract val marker: RegularFileProperty
    @get:Internal abstract override val apiBinary: RegularFileProperty
    override fun flags(): List<String> = listOf("--check", "--out", exportDir.get().asFile.absolutePath) + (if (noLine.getOrElse(false)) listOf("--no-line") else emptyList())
    override fun extraEnvironment(): Map<String, String> = mapOf("GOKT_API" to apiBinary.get().asFile.absolutePath)
    override fun beforeCommand() { marker.get().asFile.delete() }
    override fun afterCommand() { marker.get().asFile.let { it.parentFile.mkdirs(); it.writeText("ok\n") } }
}

/**
 * `goktTasks` (P-102c, ADR-0040 amendment): prints every task of the project, its own and the ones the build script registered, as one JSON line (`[{"name": ..., "group": ..., "description": ...}, ...]`),
 * which the native `gokt` lists and runs. The listing is an input computed when the task graph is built, so the task is configuration cache compatible and never reads the project at execution.
 */
@DisableCachingByDefault(because = "prints to the console")
abstract class GoktTasksTask : DefaultTask() {
    /** The JSON text of the listing. */
    @get:Input abstract val listing: Property<String>

    @TaskAction
    fun print() {
        println(listing.get())
    }

    internal companion object {
        /**
         * The tasks of [project] by name as JSON, a task without a group in `other` (like `gradle tasks --all`); the realised tasks only, no hidden ones (a name that starts with a dot).
         * Every task carries the Gradle path of its project (`"project":":app-a"`, P-172): `goktTasks` started in the root of a workspace prints one line per project, in any order, and the
         * native `gokt` names the tasks of the other projects by path (`:app-a:goktRun`).
         */
        fun listing(project: org.gradle.api.Project): String {
            val entries = project.tasks.names.sorted().mapNotNull { name -> project.tasks.findByName(name) }.filter { !it.name.startsWith(".") }
            val path = json(project.path)
            return entries.joinToString(",", "[", "]") { t ->
                """{"name":${json(t.name)},"group":${json(t.group ?: "other")},"description":${json(t.description ?: "")},"project":$path}"""
            }
        }

        private fun json(text: String): String = buildString {
            append('"')
            for (c in text) when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
            append('"')
        }
    }
}

/**
 * `build/gokt/bindings` is a function of the inputs of [GoktCommandTask] and of the Kotlin tests: cacheable (P-48). P-173: the stubs cover the `go.*` imports of the tests too (the IDE
 * analyses them with the sources, P-45), so a Go package that only a test imports resolves.
 */
@CacheableTask
abstract class GoktStubsTask : GoktCommandTask() {
    @get:OutputDirectory abstract val stubs: DirectoryProperty
    /** The Kotlin tests (`test` of `gokt.yaml`): their `import go.*` lines are bound too. */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val testSources: ConfigurableFileCollection
}

/**
 * `gen/` is a function of the inputs of [GoktCommandTask] (relative `//line` paths, no absolute path, deterministic output): cacheable (P-48). The stubs that the build also
 * writes below `build/gokt/bindings` are the output of [GoktStubsTask], not declared here. A debug build (absolute paths) is [GoktDebugTask], never cached.
 */
@CacheableTask
abstract class GoktBuildTask : GoktCommandTask() {
    @get:OutputDirectory abstract val genDir: DirectoryProperty
}

/**
 * `goktBuildProd` (P-379 phase 2, ADR-0057): `gokt build --prod`, `gen/` compiled as a closed world (P-401, `prod.devirtualize` of `gokt.yaml`, an input through [config]) plus the
 * project's PGO profile (`prod.pgo` of `gokt.yaml`) copied to `gen/cmd/<app>/default.pgo`. The inputs of [GoktBuildTask] plus the profile file ([profile]: its bytes, not its name); the
 * task type is the mode (a prod and a dev output never share a build cache entry). A `goktBuild` after it removes the profile again. The two tasks write the same directory, so
 * run one of them per build.
 */
@CacheableTask
abstract class GoktBuildProdTask : GoktBuildTask() {
    /** `prod.pgo` of `gokt.yaml`, when the file exists (a missing one is reported by `gokt` with its place in `gokt.yaml`). */
    @get:InputFile @get:Optional @get:PathSensitive(PathSensitivity.NONE) abstract val profile: RegularFileProperty
    override fun flags(): List<String> = listOf("--prod")
}

@DisableCachingByDefault(because = "runs the program")
abstract class GoktRunTask : GoktCommandTask() {
    @get:Input @get:Optional @get:Option(option = "args", description = "Program arguments, space separated: --args=\"a b\"") abstract val args: Property<String>
    override fun programArgs(): List<String> = args.orNull?.split(' ')?.filter { it.isNotBlank() }.orEmpty()
}

/**
 * `goktTest` (P-45, ADR-0031): `gokt test` (the native `gokt`, P-252c): compiles the Kotlin tests with the sources (the compile in the warm compiler process like [GoktBuildTask]),
 * then `go test ./...` in the project with the build tags of the project and the rules of `gokt test` (P-239). Flags for `go test`: `--args="-run TestX -v"`. Never up to date
 * and never cached: it runs the tests.
 */
@DisableCachingByDefault(because = "runs the tests")
abstract class GoktTestTask : GoktCommandTask() {
    @get:Input @get:Optional @get:Option(option = "args", description = "Flags of go test, space separated: --args=\"-run TestX -v\"") abstract val args: Property<String>
    /** The Kotlin tests: compiled by this task, so they are inputs of it (not of `goktBuild`, which leaves them out). */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val testSources: ConfigurableFileCollection
    /** `test` of `gokt.yaml`, relative to the project. */
    @get:Input abstract val configTest: Property<String>

    override fun programArgs(): List<String> = args.orNull?.split(' ')?.filter { it.isNotBlank() }.orEmpty()
}

@DisableCachingByDefault(because = "a debug build holds absolute paths of this machine, and the task starts a debugger")
abstract class GoktDebugTask : GoktCommandTask() {
    @get:Input @get:Optional @get:Option(option = "args", description = "Program arguments, space separated") abstract val args: Property<String>
    @get:Input @get:Optional @get:Option(option = "break", description = "Breakpoint File.kt:line (repeatable)") abstract val breakpoints: ListProperty<String>
    @get:Input @get:Optional @get:Option(option = "listen", description = "Delve address, default 127.0.0.1:2345") abstract val listen: Property<String>
    override val needsDelve: Boolean get() = true
    override fun flags(): List<String> = (if (listen.isPresent) listOf("--listen", listen.get()) else emptyList()) + breakpoints.getOrElse(emptyList()).flatMap { listOf("--break", it) }
    override fun programArgs(): List<String> = args.orNull?.split(' ')?.filter { it.isNotBlank() }.orEmpty()
}

/** `go env GOVERSION` of the Go on PATH, `unavailable` when there is none (the task then says so with an install hint); an input of the tasks that bind (P-48). */
internal fun goVersionOf(): String = try {
    val p = ProcessBuilder("go", "env", "GOVERSION").redirectErrorStream(true).start()
    val text = p.inputStream.bufferedReader().use { it.readText() }.trim()
    if (p.waitFor() == 0) text else "unavailable"
} catch (e: java.io.IOException) { "unavailable" }

/**
 * [goVersionOf] as a value source: Gradle runs it at execution time, not while the configuration cache is stored, and records the result as an input (P-91; a plain
 * `provider { }` starts `go` at configuration time, which the configuration cache refuses).
 */
internal abstract class GoVersionSource : ValueSource<String, ValueSourceParameters.None> {
    override fun obtain(): String = goVersionOf()
}

/**
 * The analysis of `-PideProbe` (P-265): Kotlin's metadata compiler (FIR frontend and checkers, no Fir2Ir, no JVM backend, which needs JVM symbols such as `kotlin.ranges.ClosedRange`
 * that the gokotlin stdlib does not have) over the sources the IDE sees. Its diagnostics are printed as the Kotlin Gradle plugin prints them (`e: file:///path:line:col message`);
 * any error fails the task. Nothing it writes (a metadata klib in [outputDir]) is used.
 */
@DisableCachingByDefault(because = "an analysis; the result is its diagnostics")
abstract class GoktProbeTask @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Classpath abstract val compilerClasspath: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.ABSOLUTE) abstract val sources: ConfigurableFileCollection
    @get:Input abstract val arguments: ListProperty<String>
    @get:Internal abstract val workingDir: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun analyse() {
        val out = outputDir.get().asFile.also { it.deleteRecursively(); it.mkdirs() }
        val cwd = workingDir.get().asFile
        val bytes = java.io.ByteArrayOutputStream()
        val result = exec.javaexec { e ->
            e.classpath = compilerClasspath
            e.mainClass.set("org.jetbrains.kotlin.cli.metadata.KotlinMetadataCompiler")
            e.maxHeapSize = "768m"
            e.workingDir = cwd
            e.args(arguments.get() + listOf("-d", out.absolutePath) + sources.files.filter { it.exists() }.map { it.absolutePath }.sorted())
            e.standardOutput = bytes
            e.errorOutput = bytes
            e.isIgnoreExitValue = true
        }
        val diagnostic = Regex("""^(.+?):(\d+):(\d+): (error|warning): (.*)$""")
        var errors = 0
        var open = false
        val other = ArrayList<String>()
        for (line in bytes.toString(Charsets.UTF_8).lines()) {
            val m = diagnostic.matchEntire(line)
            if (m != null) {
                val file = File(m.groupValues[1]).let { if (it.isAbsolute) it else File(cwd, m.groupValues[1]) }.normalize()
                val text = "${if (m.groupValues[4] == "error") "e" else "w"}: ${file.toURI().toString().replaceFirst("file:/", "file:///")}:${m.groupValues[2]}:${m.groupValues[3]} ${m.groupValues[5]}"
                if (m.groupValues[4] == "error") { errors++; logger.error(text) } else logger.warn(text)
                open = true
            } else if (open && (line.startsWith(" ") || line.startsWith("\t") || line.isBlank())) {
                // the source line and the marker under it follow a diagnostic: the Kotlin Gradle plugin does not print them
            } else {
                open = false
                if (line.isNotBlank() && !line.startsWith("warning:") && !line.startsWith("info:")) other.add(line)
            }
        }
        if (result.exitValue != 0 && errors == 0 || other.any { it.startsWith("exception:") }) {
            other.forEach { logger.error("e: $it") }
            throw GradleException("gokotlin: the probe's analysis ended with exit code ${result.exitValue} and no diagnostic")
        }
        if (errors > 0) throw GradleException("gokotlin: the probe found $errors error${if (errors == 1) "" else "s"} (see the `e: file:` lines above)")
    }
}
