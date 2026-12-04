import go.os.getwd
import go.path.filepath.join
import go.regexp.mustCompile
import go.strings.trimPrefix

/** The directory with a `go.mod`, [start] or its nearest parent; null outside a project. */
fun findProjectRoot(start: String): String? {
    var d = absolute(start)
    while (true) {
        if (isFile(join(d, "go.mod"))) return d
        val up = parentOf(d)
        if (up == d) return null
        d = up
    }
}

private val pluginLine = mustCompile("""id\("io\.github\.caspianvahagn\.gokotlin"\)\s*version\s*"([^"]+)"""")

/**
 * The gokotlin release a project pins (ADR-0033 #2): the version in the plugin line of its `build.gradle.kts`,
 * `id("io.github.caspianvahagn.gokotlin") version "v0.2.0"`; null when there is no such line (outside a project, a project without Gradle).
 */
fun pinnedVersion(root: String): String? {
    val file = join(root, "build.gradle.kts")
    if (!isFile(file)) return null
    val m = pluginLine!!.findStringSubmatch(readText(file))
    if (m.size < 2) return null
    return normalizeVersion(m[1])
}

/** `0.2.0` and `v0.2.0` are the same release; the tags and the Maven versions carry the `v`. */
fun normalizeVersion(v: String): String = if (v.startsWith("v")) v else "v$v"

/** The version the commands of this directory use: the one the project pins, else the version of this `gokt`. */
fun versionFor(cwd: String): String {
    val root = findProjectRoot(cwd) ?: return GOKT_VERSION
    return pinnedVersion(root) ?: GOKT_VERSION
}
