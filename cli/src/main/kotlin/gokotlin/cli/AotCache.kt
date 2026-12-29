package gokotlin.cli

import gokotlin.driver.CompilerJvm
import java.io.File
import java.io.IOException
import java.io.PrintStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * The start-up cache of the compiler JVM (P-250): a JDK 25 AOT cache (JEP 483/514/515) of the loaded and linked classes and the method profiles of a training build, one file per
 * toolchain and JDK in `~/.gokt/aot` ([CompilerJvm.aotFile]). Every starter (the native `gokt`, `gokt-jvm`, the Gradle plugin's `javaexec` and warm process) passes
 * `-Dgokt.aot.cache=<file>`, and `-XX:AOTCache=<file>` when the file exists. After a compiling command this JVM looks at what it got ([state]):
 *
 * - the cache was mapped: nothing to do (its time is renewed once a day, so that [AotTrainer] does not prune it);
 * - there was none: a training build is started in the background ([startTraining]), the next command starts from the cache;
 * - the JVM refused it (another JDK build, changed jars, a damaged file: the JVM then runs without it, it never fails): it is deleted and created again; when a cache that was
 *   just created is refused again within a day, it is only deleted (no endless training; `-Xmx` above 32 GB in `JAVA_OPTS` is such a case).
 *
 * Nothing here can fail a command: every problem leaves the build as it was, without a cache.
 */
object AotCache {
    /** The commands that load the compiler (the ones that bind Go packages, [BindSetup]): after them the cache is checked. */
    private val compiling = setOf("build", "run", "test", "debug", "bind", "stubs", "export", "api-dump", "api-check")
    /** At most one check per process (the warm process serves many requests). */
    private val checked = AtomicBoolean(false)

    enum class State {
        /** No cache file was named (`GOKT_AOT=off`, an old starter, a test JVM). */
        OFF,
        /** The JVM started from the cache. */
        USED,
        /** There was no cache file when the JVM started. */
        MISSING,
        /** The starter passed the cache and the JVM did not map it. */
        REFUSED,
    }

    /** What the starter of this JVM said ([CompilerJvm.AOT_PROPERTY], [CompilerJvm.AOT_USED_PROPERTY]) and whether the JVM shares a mapped archive (`java.vm.info` says `sharing`). */
    fun state(property: (String) -> String? = System::getProperty): State {
        if (property(CompilerJvm.AOT_PROPERTY).isNullOrEmpty()) return State.OFF
        if (property(CompilerJvm.AOT_USED_PROPERTY) != "true") return State.MISSING
        return if (property("java.vm.info")?.contains("sharing") == true) State.USED else State.REFUSED
    }

    /** What to do about [file] in [state] at [now] (milliseconds). */
    enum class Action { NONE, RENEW, TRAIN, DROP, DROP_AND_TRAIN }

    internal const val DAY = 24L * 60 * 60 * 1000

    fun decide(state: State, file: Path, now: Long): Action = when (state) {
        State.OFF -> Action.NONE
        State.USED -> if (now - modified(file) > DAY) Action.RENEW else Action.NONE
        // another process may have created it since this JVM started
        State.MISSING -> if (Files.isRegularFile(file)) Action.NONE else Action.TRAIN
        State.REFUSED -> {
            val marker = marker(file, "refused")
            if (Files.isRegularFile(marker) && now - modified(marker) < DAY) Action.DROP else Action.DROP_AND_TRAIN
        }
    }

    /** After the command [args] (the arguments of `gokt`) with the environment [env] of that command: the check above, once per process. Never throws. */
    fun afterCommand(args: List<String>, env: Map<String, String>) {
        if (args.firstOrNull() !in compiling) return
        if (!checked.compareAndSet(false, true)) return
        try {
            val file = System.getProperty(CompilerJvm.AOT_PROPERTY)?.takeIf { it.isNotEmpty() }?.let { Path.of(it) } ?: return
            val state = state()
            val action = decide(state, file, System.currentTimeMillis())
            if (gokotlin.driver.verboseEnabled(env)) System.err.println("gokt: start-up cache ${state.name.lowercase()}: $file" + if (action == Action.TRAIN || action == Action.DROP_AND_TRAIN) " (creating it in the background)" else "")
            apply(action, file, env, trainingFlags())
        } catch (e: Exception) {
            // the cache is an optimisation: nothing of it reaches the build
        }
    }

    /** Carries out [action] for [file]; returns the training process when one was started. */
    fun apply(action: Action, file: Path, env: Map<String, String>, flags: List<String>, workload: String = AotTrainer.SAMPLE): Process? {
        val now = System.currentTimeMillis()
        when (action) {
            Action.NONE -> return null
            Action.RENEW -> { val _ = runCatching { file.toFile().setLastModified(now) }; val _ = runCatching { Files.deleteIfExists(marker(file, "refused")) }; return null }
            Action.DROP -> { val _ = runCatching { Files.deleteIfExists(file) }; return null }
            Action.DROP_AND_TRAIN -> {
                val _ = runCatching { Files.deleteIfExists(file) } // on Windows a file that another JVM maps cannot be deleted: the rename of the new one then fails too, and that JVM keeps it
                val _ = runCatching { Files.writeString(marker(file, "refused"), "$now\n") }
            }
            Action.TRAIN -> {}
        }
        return startTraining(file, env, flags, workload)
    }

    /**
     * Starts [AotTrainer] for [file] in the background: a small JVM, detached from this command's stdio (its output goes to `<file>.log`), that runs the training build and
     * puts the cache in place. Null when the directory cannot be written (a read-only `~/.gokt`: the build goes on without a cache) or the start failed.
     */
    fun startTraining(
        file: Path, env: Map<String, String>, flags: List<String>, workload: String = AotTrainer.SAMPLE,
        java: String = javaExecutable(), classpath: String = System.getProperty("java.class.path"),
    ): Process? {
        val dir = file.toAbsolutePath().parent ?: return null
        try {
            Files.createDirectories(dir)
        } catch (e: IOException) { return null }
        if (!Files.isWritable(dir)) return null
        val failed = marker(file, "failed")
        if (Files.isRegularFile(failed) && System.currentTimeMillis() - modified(failed) < DAY) return null // a training that failed is not tried again for a day
        val command = listOf(java) + AotTrainer.SELF_FLAGS + listOf("-cp", classpath, AotTrainer::class.java.name, file.toAbsolutePath().toString(), System.currentTimeMillis().toString(), workload) + flags
        return try {
            // in the cache directory: the command's working directory may be gone before the JVM assembles the cache at exit (it then cannot start)
            val pb = ProcessBuilder(command).directory(dir.toFile())
            pb.environment().clear()
            pb.environment().putAll(env)
            pb.redirectInput(ProcessBuilder.Redirect.from(File(if (windows) "NUL" else "/dev/null")))
            pb.redirectOutput(file.resolveSibling(file.fileName.toString() + ".log").toFile())
            pb.redirectErrorStream(true)
            pb.start()
        } catch (e: Exception) { null }
    }

    /**
     * The JVM options of the training build: the ones of this JVM (so that the cache fits the process kind that asked for it), without the cache options themselves, the
     * system properties and agents; [CompilerJvm.ONE_SHOT] when they cannot be read.
     */
    fun trainingFlags(input: List<String>? = runCatching { java.lang.management.ManagementFactory.getRuntimeMXBean().inputArguments }.getOrNull()): List<String> {
        val args = input ?: return CompilerJvm.ONE_SHOT
        return args.filter { a ->
            (a.startsWith("-XX:") || a.startsWith("-Xmx") || a.startsWith("-Xms") || a.startsWith("-Xss")) &&
                !a.startsWith("-XX:AOT") && !a.startsWith("-XX:SharedArchiveFile") && !a.startsWith("-XX:+AutoCreateSharedArchive") &&
                !a.startsWith("-XX:+HeapDumpOnOutOfMemoryError") && !a.startsWith("-XX:HeapDumpPath") && !a.startsWith("-XX:ErrorFile") && !a.startsWith("-XX:Flight")
        }
    }

    internal fun marker(file: Path, kind: String): Path = file.resolveSibling(file.fileName.toString() + "." + kind)

    internal fun modified(file: Path): Long = runCatching { Files.getLastModifiedTime(file).toMillis() }.getOrDefault(0L)

    private val windows = System.getProperty("os.name").lowercase().startsWith("windows")

    internal fun javaExecutable(): String = File(System.getProperty("java.home"), if (windows) "bin/java.exe" else "bin/java").path
}

/**
 * Creates one AOT cache (P-250): `java -cp <the toolchain> gokotlin.cli.AotTrainer <cache file> <not-before millis> <workload> [JVM options of the training build...]`, started in
 * the background by [AotCache] or in the foreground by `gokt setup`. Exit code 0: the cache is there (also when another process made it meanwhile, or holds the lock and is
 * making it now); 1: it could not be made (`<file>.failed`, no new try for a day).
 *
 * 1. Takes `<file>.lock` (an OS file lock): a second creator of the same file ends at once.
 * 2. Runs the training build in a JVM of its own with `-XX:AOTCacheOutput=<file>.<pid>.tmp` (JDK 25: the JVM records while the build runs and writes the cache when it exits) and
 *    the given options, so the cache fits the processes that use it. The workload [SAMPLE] copies the bundled project `aot-sample` (frontend, lowerings, IR to Go, the binding of
 *    `fmt`, `strings`, `strconv`, `sort`, `os` and `time` from the Go standard library: no network) into a temporary directory and runs `gokt build --no-cache` there.
 * 3. Renames the temporary file to `<file>` (atomic on one file system: a JVM never sees half a cache), and removes caches of other toolchains that were not used for 30 days.
 */
object AotTrainer {
    /** The bundled training project. */
    const val SAMPLE = "sample"
    /** A JVM start and nothing else: the tests of the cache handling, which need a valid cache quickly. */
    const val VERSION = "version"

    /** The JVM options of the trainer itself (it only waits for the training build). */
    val SELF_FLAGS = listOf("-Xmx64m", "-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC")

    /** The files of the training project, below the resource directory `gokotlin/cli/aot-sample`. */
    private val sampleFiles = listOf("go.mod", "gokt.yaml", "src/main/kotlin/sample/Main.kt", "src/main/kotlin/sample/Shapes.kt")

    private const val WORKLOAD = "--workload"
    private const val TIMEOUT_MINUTES = 10L
    internal const val PRUNE_AFTER_DAYS = 30L

    @JvmStatic
    fun main(args: Array<String>) {
        // a diagnostic: `java <the options of a starter> -cp <toolchain> gokotlin.cli.AotTrainer --state` prints OFF, USED, MISSING or REFUSED
        if (args.firstOrNull() == "--state") { println(AotCache.state()); exitProcess(0) }
        if (args.firstOrNull() == WORKLOAD) {
            val _ = runCatching { workload(args.getOrNull(1) ?: SAMPLE) }
            // a normal exit: the JVM writes the cache now (whatever the build said, the classes it loaded are worth caching)
            exitProcess(0)
        }
        if (args.size < 3) { System.err.println("usage: AotTrainer <cache file> <not-before millis> <workload> [JVM options...]"); exitProcess(2) }
        exitProcess(create(Path.of(args[0]), args[1].toLongOrNull() ?: 0L, args[2], args.drop(3), System.out))
    }

    /** Creates [target] (see the class comment); messages to [log]. */
    fun create(target: Path, notBefore: Long, workload: String, flags: List<String>, log: PrintStream, java: String = AotCache.javaExecutable(), classpath: String = System.getProperty("java.class.path")): Int {
        val file = target.toAbsolutePath()
        val dir = file.parent
        val name = file.fileName.toString()
        val channel = try {
            Files.createDirectories(dir)
            FileChannel.open(dir.resolve("$name.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        } catch (e: IOException) {
            log.println("gokt: no start-up cache: $dir cannot be written (${e.message})"); return 1
        }
        channel.use {
            val lock = try { channel.tryLock() } catch (e: IOException) { null }
            if (lock == null) { log.println("gokt: another process is creating $file"); return 0 }
            try {
                if (Files.isRegularFile(file) && AotCache.modified(file) >= notBefore) return 0 // made by another process since this one was asked for
                val tmp = dir.resolve("$name.${ProcessHandle.current().pid()}.tmp")
                val started = System.nanoTime()
                val command = listOf(java) + flags + listOf("-XX:AOTCacheOutput=$tmp", CompilerJvm.AOT_QUIET, "-cp", classpath, AotTrainer::class.java.name, WORKLOAD, workload)
                val ok = try {
                    val p = ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.INHERIT).redirectInput(ProcessBuilder.Redirect.INHERIT).start()
                    if (!p.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES)) { p.destroyForcibly(); p.waitFor(); log.println("gokt: the training build took more than $TIMEOUT_MINUTES minutes") }
                    p.exitValue() == 0 && Files.isRegularFile(tmp) && Files.size(tmp) > 0
                } catch (e: Exception) {
                    log.println("gokt: the training build could not run: ${e.message}"); false
                }
                if (!ok) {
                    cleanTemp(tmp)
                    val _ = runCatching { Files.writeString(AotCache.marker(file, "failed"), "${System.currentTimeMillis()}\n") }
                    log.println("gokt: no start-up cache was created (no new try for a day; delete ${AotCache.marker(file, "failed")} to try now)")
                    return 1
                }
                try {
                    Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (e: IOException) {
                    cleanTemp(tmp)
                    log.println("gokt: the start-up cache could not be put in place: ${e.message}"); return 1
                }
                val _ = runCatching { Files.deleteIfExists(AotCache.marker(file, "failed")) }
                log.println("gokt: start-up cache $file created (${Files.size(file) / 1_000_000} MB, ${(System.nanoTime() - started) / 100_000_000 / 10.0} s)")
                prune(dir, file, System.currentTimeMillis())
                return 0
            } finally {
                val _ = runCatching { lock.release() }
            }
        }
    }

    private fun cleanTemp(tmp: Path) {
        val _ = runCatching { Files.deleteIfExists(tmp) }
        val _ = runCatching { Files.deleteIfExists(tmp.resolveSibling(tmp.fileName.toString() + ".config")) }
    }

    /** Removes the caches of [dir] other than [keep] that were not used for [PRUNE_AFTER_DAYS] days (with their markers and logs), and temporary files older than a day. */
    fun prune(dir: Path, keep: Path, now: Long) {
        val files = runCatching { Files.list(dir).use { s -> s.toList() } }.getOrDefault(emptyList())
        for (f in files) {
            val n = f.fileName.toString()
            if (!n.startsWith("gokt-")) continue
            val age = now - AotCache.modified(f)
            when {
                n.endsWith(".tmp") || n.endsWith(".tmp.config") -> if (age > AotCache.DAY) { val _ = runCatching { Files.deleteIfExists(f) } }
                n.endsWith(".aot") && f != keep && age > PRUNE_AFTER_DAYS * AotCache.DAY -> {
                    val _ = runCatching { Files.deleteIfExists(f) }
                    for (suffix in listOf(".log", ".lock", ".failed", ".refused")) { val _ = runCatching { Files.deleteIfExists(f.resolveSibling(n + suffix)) } }
                }
            }
        }
    }

    /** The training build in this JVM. */
    private fun workload(kind: String) {
        if (kind == VERSION) { println(BuildInfo.line); return }
        val dir = Files.createTempDirectory("gokt-aot-sample-")
        try {
            for (rel in sampleFiles) {
                val target = dir.resolve(rel)
                Files.createDirectories(target.parent)
                AotTrainer::class.java.getResourceAsStream("/gokotlin/cli/aot-sample/$rel")!!.use { Files.copy(it, target) }
            }
            val code = Cli.execute(listOf("build", "--no-cache"), dir, System.out, System.err, null, System.getenv())
            if (code != 0) {
                // no Go, no gokt-bind: the Kotlin half of the sample still trains the frontend and the backend
                System.err.println("gokt: the training build failed (exit $code); training with the Go-free part of the sample")
                val shapes = dir.resolve("src/main/kotlin/sample/Shapes.kt")
                gokotlin.driver.Driver.compile(listOf(shapes), dir.resolve("gen-fallback"), dir, packageName = "sample")
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
