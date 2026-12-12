package gokotlin.driver

import java.io.File
import java.security.MessageDigest

/**
 * P-250: the JVM options of every compiler process that gokotlin starts, and the AOT cache (JDK 25, JEP 483/514/515) they start from. One place for the JVM starters
 * written in Kotlin: the Gradle plugin's `javaexec` and its warm processes ([forOneShot], [forWorker]). The two other starters carry the same rules in their own language:
 * the native `gokt` (`launcher/src/main/kotlin/Aot.kt`) and the `gokt-jvm` start script (`cli/build.gradle.kts`); `docs/dialect.md` ("JVM settings and the start-up cache")
 * is the table of all of them.
 *
 * The AOT cache of a toolchain is `<GOKT_HOME or ~/.gokt>/aot/gokt-<key>.aot`, the key a hash of the Java executable and the class path ([aotFile]). A starter passes
 * `-D[AOT_PROPERTY]=<file>` always and `-XX:AOTCache=<file>` when the file exists; the compiler JVM (`gokotlin.cli.AotCache`) then sees whether the JVM mapped it and
 * creates it (missing) or creates it again (the JVM refused it: another JDK build, changed jars) in the background after its command. The JVM never fails on a missing,
 * foreign or damaged cache (it runs without one, checked on JDK 25.0.5); its messages about the cache go to stdout by default, which is the protocol of the warm process and
 * the output of `gokt run`, so they are switched off ([AOT_QUIET]).
 *
 * This file is compiled into `compiler/driver`, and as a plain source copy into `gradle-plugin` (like [WorkerProtocol]): no other dependencies, no JDK API newer than 17.
 */
object CompilerJvm {
    /**
     * A compile in a JVM of its own (`gokt-jvm`, the native `gokt`, `javaexec` of the plugin). Measured on hello, `tests/e2e/gin_sqlite` and genki (P-250 completion note):
     * the parallel collector is as fast as G1 with less memory for a process that ends after one build; the heap limit replaces the JVM default of a quarter of the RAM.
     */
    val ONE_SHOT: List<String> = listOf("-XX:+UseParallelGC", "-Xmx1536m", "-XX:MaxMetaspaceSize=512m")

    /** The warm process of the Gradle plugin (ADR-0032): G1 (it gives memory back while it lives), its heap limit is the plugin's `gokotlin.worker.maxHeap`. */
    fun worker(heap: String): List<String> = listOf("-Xmx$heap", "-XX:MaxMetaspaceSize=512m")

    /** The system property that names the cache file of this process ([aotArgs]); the compiler JVM creates the file when it is missing or was refused. */
    const val AOT_PROPERTY = "gokt.aot.cache"
    /** Set (`true`) when the starter passed `-XX:AOTCache`: the compiler JVM then tells a refused cache from a missing one. */
    const val AOT_USED_PROPERTY = "gokt.aot.used"
    /** The JVM's own messages about the cache (`[aot]` and `[cds]` log tags) are off: by default they go to stdout. */
    const val AOT_QUIET = "-Xlog:aot*=off,cds*=off"

    /** JVM options that cannot be combined with `-XX:AOTCache` (the JVM refuses to start, or the user chose the cache): when one is in `JAVA_TOOL_OPTIONS` or `JDK_JAVA_OPTIONS`, no cache is used. */
    val AOT_CONFLICTS = listOf("-Xshare", "SharedArchiveFile", "SharedClassListFile", "DumpLoadedClassList", "AOTCache", "AOTMode", "AOTConfiguration")

    /**
     * `GOKT_JVM_OPTS`: JVM options of the user for a one-shot compiler JVM, after gokotlin's own (so `-Xmx8g` there wins over [ONE_SHOT]); the `gokt-jvm` script reads the
     * same variable. Split at white space (no quoting).
     */
    fun userOptions(env: Map<String, String>): List<String> = env["GOKT_JVM_OPTS"]?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() } ?: emptyList()

    /** Why no AOT cache is used with [env], or null when one is: `GOKT_AOT=off` (also `0`, `false`), or a conflicting option in the options of the user or of every JVM. */
    fun aotDisabled(env: Map<String, String>): String? {
        val switch = env["GOKT_AOT"]?.trim()?.lowercase()
        if (switch == "off" || switch == "0" || switch == "false") return "GOKT_AOT=$switch"
        for (name in listOf("GOKT_JVM_OPTS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS")) {
            val value = env[name] ?: continue
            AOT_CONFLICTS.firstOrNull { value.contains(it) }?.let { return "$name contains $it" }
        }
        return null
    }

    /** The directory of the caches: `$GOKT_HOME/aot`, else `~/.gokt/aot` ([userHome]). */
    fun aotDir(env: Map<String, String>, userHome: String): File {
        val home = env["GOKT_HOME"]?.takeIf { it.isNotEmpty() } ?: File(userHome, ".gokt").path
        return File(home, "aot")
    }

    /** The cache file of the JVM [java] with [classpath] (the entries joined with the path separator, in order): one file per toolchain and JDK path. */
    fun aotFile(dir: File, java: String, classpath: String): File = File(dir, "gokt-${aotKey(java, classpath)}.aot")

    /** The first 16 hex digits of the SHA-256 of `<java>\n<classpath>`; the native `gokt` computes the same. */
    fun aotKey(java: String, classpath: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$java\n$classpath".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(16)
    }

    /**
     * The cache options of a compiler JVM: none when [aotDisabled]; else `-Dgokt.aot.cache=<file>`, and when [file] exists `-XX:AOTCache=<file>` with the JVM's messages
     * about it off. A missing directory or file is no error: the compiler JVM creates them after its command.
     */
    fun aotArgs(file: File, env: Map<String, String>): List<String> {
        if (aotDisabled(env) != null) return emptyList()
        val base = listOf("-D$AOT_PROPERTY=${file.path}")
        return if (file.isFile) base + listOf("-XX:AOTCache=${file.path}", AOT_QUIET, "-D$AOT_USED_PROPERTY=true") else base
    }

    /**
     * The options of a one-shot compiler JVM for [java] with [classpath]: [ONE_SHOT] (with `-Xmx[heap]` instead of its heap limit when [heap] is given), the cache in
     * `~/.gokt/aot` ([aotArgs]) and the user's [userOptions].
     */
    fun forOneShot(java: String, classpath: String, env: Map<String, String>, userHome: String, heap: String? = null): List<String> =
        ONE_SHOT.map { if (heap != null && it.startsWith("-Xmx")) "-Xmx$heap" else it } + aotArgs(aotFile(aotDir(env, userHome), java, classpath), env) + userOptions(env)

    /** The options of a warm process with [heap]: [worker] and the cache of the same toolchain ([aotArgs]). */
    fun forWorker(heap: String, java: String, classpath: String, env: Map<String, String>, userHome: String): List<String> =
        worker(heap) + aotArgs(aotFile(aotDir(env, userHome), java, classpath), env)
}
