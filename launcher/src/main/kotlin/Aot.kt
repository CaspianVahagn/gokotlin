import go.crypto.sha256.new
import go.os.create
import go.os.environ
import go.os.exec.command
import go.os.getenv
import go.os.statResult
import go.path.filepath.join
import go.strings.fields

// P-250: the JVM options of the compiler and its start-up cache, the same rules as `CompilerJvm` of the JVM side (compiler/driver/src/shared/kotlin/gokotlin/driver/CompilerJvm.kt;
// docs/dialect.md "JVM settings and the start-up cache" is the table of every starter). Keep the two in step: the launcher test compares the lists with the JVM file.

/** The options of a compile in a JVM of its own (`CompilerJvm.ONE_SHOT`): the parallel collector, an explicit heap limit instead of a quarter of the RAM. */
val ONE_SHOT_OPTIONS = listOf("-XX:+UseParallelGC", "-Xmx1536m", "-XX:MaxMetaspaceSize=512m")

/** The JVM's messages about the cache go to stdout by default: off. */
const val AOT_QUIET = "-Xlog:aot*=off,cds*=off"

/** Options that cannot be combined with `-XX:AOTCache` (the JVM would not start) or that mean the user chose a cache: in `GOKT_JVM_OPTS`, `JAVA_TOOL_OPTIONS` or `JDK_JAVA_OPTIONS` they turn the cache off. */
val AOT_CONFLICTS = listOf("-Xshare", "SharedArchiveFile", "SharedClassListFile", "DumpLoadedClassList", "AOTCache", "AOTMode", "AOTConfiguration")

/** The options of the trainer process itself (`AotTrainer.SELF_FLAGS`): it only waits for the training build. */
val AOT_TRAINER_OPTIONS = listOf("-Xmx64m", "-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC")

/** Why no start-up cache is used, or null: `GOKT_AOT=off` (also `0`, `false`), or an option of [AOT_CONFLICTS] in the options that every JVM reads. */
fun aotDisabled(env: (String) -> String): String? {
    val switch = env("GOKT_AOT").trim().lowercase()
    if (switch == "off" || switch == "0" || switch == "false") return "GOKT_AOT=$switch"
    for (name in listOf("GOKT_JVM_OPTS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS")) {
        val value = env(name)
        for (c in AOT_CONFLICTS) {
            if (value.contains(c)) return "$name contains $c"
        }
    }
    return null
}

/** The first 16 hex digits of the SHA-256 of `<java>\n<classpath>` (`CompilerJvm.aotKey`). */
fun aotKey(java: String, classpath: String): String {
    val h = new()!!
    h.write("$java\n$classpath".encodeToByteArray())
    return hex(h.sum(null)).substring(0, 16)
}

/** The cache file of the JVM [java] with [classpath]: `<GOKT_HOME or ~/.gokt>/aot/gokt-<key>.aot`. */
fun aotFile(s: Settings, java: String, classpath: String): String = join(s.home, "aot", "gokt-${aotKey(java, classpath)}.aot")

/** The cache options for [file] (`CompilerJvm.aotArgs`): none when the cache is off, else the property that names the file, and `-XX:AOTCache` when it exists. */
fun aotArgs(file: String, env: (String) -> String): List<String> {
    if (aotDisabled(env) != null) return emptyList()
    val base = listOf("-Dgokt.aot.cache=$file")
    if (!isFile(file)) return base
    return base + listOf("-XX:AOTCache=$file", AOT_QUIET, "-Dgokt.aot.used=true")
}

/** `GOKT_JVM_OPTS`: the user's JVM options, after gokotlin's own (`-Xmx8g` there wins); split at white space, as `CompilerJvm.userOptions`. */
fun userJvmOptions(env: (String) -> String): List<String> = fields(env("GOKT_JVM_OPTS")).map { it!! }

/** The JVM options of a delegated command: [ONE_SHOT_OPTIONS], the start-up cache of [java] with [classpath], and `GOKT_JVM_OPTS`. */
fun compilerOptions(s: Settings, java: String, classpath: String, env: (String) -> String = { getenv(it) }): List<String> =
    ONE_SHOT_OPTIONS + aotArgs(aotFile(s, java, classpath), env) + userJvmOptions(env)

/**
 * `gokt setup` (P-250): creates the start-up cache of [java] with [classpath] now, in the foreground (`gokotlin.cli.AotTrainer`, a training build of a bundled sample, no network),
 * instead of in the background after the first build. Says what happened; never fails the setup (a toolchain from before P-250 has no trainer: no cache then).
 */
fun prepareAot(s: Settings, java: String, classpath: String, extraEnv: List<String>) {
    val reason = aotDisabled { getenv(it) }
    if (reason != null) {
        println("gokt: start-up cache off ($reason)")
        return
    }
    val file = aotFile(s, java, classpath)
    if (isFile(file)) {
        println("gokt: start-up cache ready at $file")
        return
    }
    note("creating the start-up cache of the compiler (a training build, once per toolchain and JDK)")
    val log = "$file.log"
    ensureDir(parentOf(file))
    val args = AOT_TRAINER_OPTIONS + listOf("-cp", classpath, "gokotlin.cli.AotTrainer", file, "0", "sample") + ONE_SHOT_OPTIONS
    val code = runLogged(java, args, extraEnv, log)
    val size = statResult(file).getOrNull()?.size() ?: 0L
    if (code == 0 && size > 0) println("gokt: start-up cache ready at $file (${megabytes(size)})")
    else println("gokt: no start-up cache was created (exit $code, see $log); builds work without it")
}

/** Runs [name] with [args] to completion, its output (stdout and stderr) into the file [log]; the exit code, 127 when it cannot be started. */
fun runLogged(name: String, args: List<String>, extraEnv: List<String>, log: String): Int {
    val out = try { create(log) } catch (e: GoError) { null }
    val cmd = command(name, *args.toTypedArray())
    cmd.env = (environ() + extraEnv).toMutableList()
    if (out != null) {
        cmd.stdout = out
        cmd.stderr = out
    }
    val code = try {
        cmd.run()
        0
    } catch (e: GoError) {
        cmd.processState?.exitCode() ?: 127
    }
    out?.close()
    return if (code < 0) 127 else code
}
