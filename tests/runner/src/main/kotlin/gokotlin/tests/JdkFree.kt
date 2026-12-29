package gokotlin.tests

import java.nio.file.Files
import java.nio.file.Path

/**
 * The environment of a step that must run without a JDK (P-44: a Go developer who `go get`s an exported library has none): `PATH` without any directory that holds `java` (or another
 * JDK tool), `JAVA_HOME` unset. A directory that holds `java` and other tools (`/usr/bin`) is replaced by a directory of symbolic links to everything in it but the JDK tools, so `go`,
 * `gcc` and `git` stay reachable. [reachable] is the check that makes the step real: the step fails when it finds `java` on the path it is about to use.
 */
object JdkFree {
    /** The names of the programs of a JDK or JRE that must not be reachable. */
    val JDK_TOOLS = setOf("java", "javac", "jar", "jshell", "jlink", "jcmd", "javadoc", "keytool")

    /** A directory with a JDK tool that also holds one of these is kept as a directory of links (`/usr/bin`). */
    private val KEEP = setOf("go", "gofmt", "gcc", "cc", "git")

    private fun isTool(name: String) = name.removeSuffix(".exe") in JDK_TOOLS

    /** The first JDK tool found on [path] (`<dir>/<name>`), or null. */
    fun reachable(path: String): String? {
        for (d in path.split(java.io.File.pathSeparator).filter { it.isNotEmpty() }) {
            val dir = Path.of(d)
            if (!Files.isDirectory(dir)) continue
            Files.list(dir).use { s -> s.filter { isTool(it.fileName.toString()) && Files.exists(it) }.findFirst() }.orElse(null)?.let { return it.toString() }
        }
        return null
    }

    /** [path] without the JDK tools; the directories made for it are below [scratch]. */
    fun withoutJava(path: String, scratch: Path): String {
        val out = ArrayList<String>()
        for ((i, d) in path.split(java.io.File.pathSeparator).filter { it.isNotEmpty() }.withIndex()) {
            val dir = Path.of(d)
            val entries = if (Files.isDirectory(dir)) Files.list(dir).use { s -> s.toList() } else emptyList()
            if (entries.none { isTool(it.fileName.toString()) }) { out += d; continue }
            if (entries.none { it.fileName.toString() in KEEP }) continue // the bin directory of a JDK: no Go tool is lost by leaving it out
            val shadow = Files.createDirectories(scratch.resolve("bin$i"))
            for (e in entries) if (!isTool(e.fileName.toString())) { val _ = runCatching { Files.createSymbolicLink(shadow.resolve(e.fileName.toString()), e.toAbsolutePath()) } }
            out += shadow.toString()
        }
        return out.joinToString(java.io.File.pathSeparator)
    }
}
