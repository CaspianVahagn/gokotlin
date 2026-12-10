import go.os.getwd
import go.path.filepath.join
import go.path.filepath.relResult
import go.regexp.mustCompile
import go.regexp.quoteMeta

/**
 * The directory of the project that contains [start]: [start] or its nearest parent with a `go.mod` or a `gokt.yaml` (P-178, GK-040: the search stops at the first `gokt.yaml`, so a
 * project without a `go.mod` is never mistaken for the project of a parent directory); null outside a project. The JVM CLI searches the same way (`ProjectLayout.findRoot`).
 */
fun findProjectDir(start: String): String? {
    var d = absolute(start)
    while (true) {
        if (isFile(join(d, "go.mod")) || isFile(join(d, "gokt.yaml"))) return d
        val up = parentOf(d)
        if (up == d) return null
        d = up
    }
}

/** The directory with a `go.mod` of the project that contains [start] ([findProjectDir]); null outside a project and for a `gokt.yaml` without a `go.mod` ([projectWithoutGoMod]). */
fun findProjectRoot(start: String): String? {
    val d = findProjectDir(start) ?: return null
    return if (isFile(join(d, "go.mod"))) d else null
}

/** The problem of [start] when its project directory has a `gokt.yaml` and no `go.mod` (P-178), else null. */
fun projectWithoutGoMod(start: String): String? {
    val d = findProjectDir(start) ?: return null
    return if (isFile(join(d, "go.mod"))) null else noGoModMessage(d)
}

/** The message of a directory [dir] with a `gokt.yaml` and no `go.mod` (P-178): the text of the JVM CLI (`ProjectLayout.noGoMod`). */
fun noGoModMessage(dir: String): String {
    val base = go.path.filepath.base(dir)
    val name = if (base == "/" || base == ".") dir else "$base/"
    return "${name}gokt.yaml found but no go.mod in $name: a gokotlin project is a Go module, run go mod init <module> in $dir (gokt init or gokt add app|lib writes a new project)"
}

/** `gokt: project <root>` when [root] is not the working directory [cwd] or under `--verbose` (P-178), as the JVM CLI does. */
fun announceRoot(root: String, cwd: String) {
    if (root != absolute(cwd) || verboseOutput()) note("project $root")
}

private val pluginLine = mustCompile("""id\s*\(\s*"io\.github\.caspianvahagn\.gokotlin"\s*\)\s*version\s*(?:"([^"]+)"|([A-Za-z_][A-Za-z0-9_]*))""")

// a version catalog entry of the plugin (P-132, Q356): `gokotlin = { id = "io.github.caspianvahagn.gokotlin", version = "v0.2.0" }` or `version.ref = "gokt"`
private val catalogLine = mustCompile("""io\.github\.caspianvahagn\.gokotlin.*version(?:\.ref)?\s*=\s*"([^"]+)"""")
private val catalogRef = mustCompile("""version\.ref\s*=\s*"([^"]+)"""")

/** The value of the Kotlin `val [name] = "..."` of [text], else the `name=value` of a properties file; null when neither is there. */
private fun definedValue(name: String, build: String, properties: String): String? {
    val quoted = quoteMeta(name)
    val v = mustCompile("""(?m)^\s*(?:val|var)\s+$quoted\s*(?::\s*String\s*)?=\s*"([^"]+)"""").findStringSubmatch(build)
    if (v.size >= 2) return v[1]
    val p = mustCompile("""(?m)^\s*$quoted\s*[=:]\s*(\S+)\s*$""").findStringSubmatch(properties)
    return if (p.size >= 2) p[1] else null
}

/** `"$v"` / `"${v}"` inside a version string: the variable is looked up with [definedValue]. */
private fun interpolated(text: String, build: String, properties: String): String? {
    val m = mustCompile("""^\$\{?([A-Za-z_][A-Za-z0-9_]*)\}?$""").findStringSubmatch(text)
    return if (m.size >= 2) definedValue(m[1], build, properties) else text
}

private fun readIfFile(path: String): String = if (isFile(path)) readText(path) else ""

/** The version of the plugin in a version catalog (`gradle/libs.versions.toml`), or null. */
private fun catalogVersion(root: String): String? {
    val toml = readIfFile(join(root, "gradle", "libs.versions.toml"))
    for (line in toml.lines()) {
        val m = catalogLine.findStringSubmatch(line)
        if (m.size < 2) continue
        val ref = catalogRef.findStringSubmatch(line)
        if (ref.size < 2) return m[1]
        val key = quoteMeta(ref[1])
        val v = mustCompile("""(?m)^\s*$key\s*=\s*"([^"]+)"""").findStringSubmatch(toml)
        return if (v.size >= 2) v[1] else null
    }
    return null
}

/**
 * The root of the Gradle build that the project at [projectRoot] belongs to (P-169, P-170): the nearest directory with `settings.gradle.kts` (or `settings.gradle`) from [projectRoot]
 * upwards, when that is [projectRoot] itself or its settings name the project (`"app-a"`, `":app-a"`); else [projectRoot]. The wrapper, `gradle.properties` and the plugin version of a
 * workspace live there.
 */
fun gradleRootFor(projectRoot: String): String {
    var d = projectRoot
    while (true) {
        val kts = join(d, "settings.gradle.kts")
        val groovy = join(d, "settings.gradle")
        if (isFile(kts) || isFile(groovy)) {
            if (d == projectRoot) return d
            val rel = relResult(d, projectRoot).getOrNull()?.replace("\\", "/") ?: return projectRoot
            val settings = if (isFile(kts)) readText(kts) else readText(groovy)
            return if (settings.contains("\"$rel\"") || settings.contains("\":${rel.replace("/", ":")}\"") || settings.contains("'$rel'") || settings.contains("':${rel.replace("/", ":")}'")) d else projectRoot
        }
        val up = parentOf(d)
        if (up == d) return projectRoot
        d = up
    }
}

/**
 * The gokotlin release a project pins (ADR-0033 #2, P-132): the version of the plugin line `id("io.github.caspianvahagn.gokotlin") version "v0.2.0"` of `build.gradle.kts`
 * (or `settings.gradle.kts`), where the version may also be a variable (`val goktVersion = "v0.2.0"`, `gradle.properties`) or `"$goktVersion"`, or the plugin comes from a version
 * catalog (`alias(libs.plugins.gokotlin)`, `gradle/libs.versions.toml`). Null when there is no such line (outside a project, a project without Gradle).
 */
fun pinnedVersion(root: String): String? {
    val own = pinnedIn(root)
    if (own != null) return own
    // a project of a workspace applies the plugin without a version: the root of the build declares it (P-169)
    val build = gradleRootFor(root)
    return if (build == root) null else pinnedIn(build)
}

private fun pinnedIn(root: String): String? {
    val build = readIfFile(join(root, "build.gradle.kts"))
    val settings = readIfFile(join(root, "settings.gradle.kts"))
    if (build.isEmpty() && settings.isEmpty()) return null
    val properties = readIfFile(join(root, "gradle.properties"))
    for (text in listOf(build, settings)) {
        val m = pluginLine.findStringSubmatch(text)
        if (m.size < 3) continue
        val found = if (m[1].isNotEmpty()) interpolated(m[1], build + "\n" + settings, properties) else definedValue(m[2], build + "\n" + settings, properties)
        if (found != null) return normalizeVersion(found)
    }
    return catalogVersion(root)?.let { normalizeVersion(it) }
}

/** `0.2.0` and `v0.2.0` are the same release; the tags and the Maven versions carry the `v`. */
fun normalizeVersion(v: String): String = if (v.startsWith("v")) v else "v$v"

/** The version the commands of this directory use: the one the project pins, else the version of this `gokt`. */
fun versionFor(cwd: String): String {
    // a project without a go.mod (P-178) still pins its version: the JVM compiler of that version says what is wrong
    val root = findProjectDir(cwd) ?: return GOKT_VERSION
    return pinnedVersion(root) ?: GOKT_VERSION
}
