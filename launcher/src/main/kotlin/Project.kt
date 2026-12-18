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

/** The text of `settings.gradle.kts` (else `settings.gradle`) in [dir]; null when there is neither. */
fun settingsTextOf(dir: String): String? {
    val kts = join(dir, "settings.gradle.kts")
    if (isFile(kts)) return readText(kts)
    val groovy = join(dir, "settings.gradle")
    return if (isFile(groovy)) readText(groovy) else null
}

/** The quoted strings of [text] (`"a"`, `'b'`), in order. */
private fun quotedStrings(text: String): List<String> {
    val out = ArrayList<String>()
    var i = 0
    while (i < text.length) {
        val q = text[i]
        if (q != '"' && q != '\'') {
            i++
            continue
        }
        val end = text.indexOf(q, i + 1)
        if (end < 0) break
        out.add(text.substring(i + 1, end))
        i = end + 1
    }
    return out
}

/**
 * The gokotlin projects of the Gradle build at [root] (P-172): the directories of the `include("a", ":b:c")` / `include 'a'` lines of its settings (`:b:c` is `b/c`, the project directory
 * Gradle gives it) that have a `go.mod`, relative to [root] with `/`, sorted. Comment lines do not count; a project that the settings move to another directory (`projectDir = ...`) is not seen.
 */
fun includedProjects(root: String): List<String> {
    val text = settingsTextOf(root) ?: return emptyList()
    val out = ArrayList<String>()
    for (raw in text.lines()) {
        val line = raw.trim()
        if (!line.startsWith("include") || line.startsWith("includeBuild")) continue
        for (name in quotedStrings(line.substringBefore("//"))) {
            val rel = name.removePrefix(":").replace(":", "/")
            if (rel.isEmpty() || out.contains(rel)) continue
            if (isFile(join(root, rel, "go.mod"))) out.add(rel)
        }
    }
    return out.sorted()
}

/**
 * The root of a Gradle build of several gokotlin projects (P-169) that [start] is in, when [start] is in no project (P-172): the nearest directory from [start] upwards with a
 * `settings.gradle.kts` (or `settings.gradle`), when the settings include a gokotlin project ([includedProjects]) or hold the marker block of `gokt add` (a workspace without projects yet);
 * null otherwise. The root of a single project that grew projects (P-170) has a `go.mod`: it is a project ([findProjectRoot]).
 */
fun findWorkspaceRoot(start: String): String? {
    if (findProjectDir(start) != null) return null
    var d = absolute(start)
    while (true) {
        val settings = settingsTextOf(d)
        if (settings != null) return if (settings.contains(BuildFiles.BEGIN) || includedProjects(d).isNotEmpty()) d else null
        val up = parentOf(d)
        if (up == d) return null
        d = up
    }
}

/** The directory whose Gradle build the commands of [cwd] use: the project ([findProjectRoot]), else the root of the workspace that [cwd] is in ([findWorkspaceRoot]); null outside both. */
fun findGradleDir(cwd: String): String? = findProjectRoot(cwd) ?: findWorkspaceRoot(cwd)

/** The Gradle path of the project at [projectRoot] (P-172): `:` for the root of its build (a workspace root too), `:app-a` for a project of a workspace. */
fun gradlePathOf(projectRoot: String): String {
    val build = gradleRootFor(projectRoot)
    if (build == projectRoot) return ":"
    val rel = relResult(build, projectRoot).getOrNull()?.replace("\\", "/") ?: return ":"
    return ":" + rel.replace("/", ":")
}

/** True when the build files of [root] declare the gokotlin plugin: a pinned version ([pinnedVersion]), or the plugin id without one (a local checkout as an included build). */
fun declaresPlugin(root: String): Boolean =
    pinnedVersion(root) != null || readIfFile(join(root, "build.gradle.kts")).contains("\"${BuildFiles.PLUGIN_ID}\"") || readIfFile(join(root, "settings.gradle.kts")).contains("\"${BuildFiles.PLUGIN_ID}\"")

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
 * The gokotlin release a project pins (ADR-0033 #2, P-132), as its Maven version ([mavenVersionOf], ADR-0037): the version of the plugin line `id("io.github.caspianvahagn.gokotlin") version "v0.2.0"` of `build.gradle.kts`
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
        if (found != null) return mavenVersionOf(found)
    }
    return catalogVersion(root)?.let { mavenVersionOf(it) }
}

/**
 * The Go version (`vX.Y.Z`: the tags `rt/vX.Y.Z`, `gokt/vX.Y.Z`, `go install ...@`, `rt` in go.mod) of a Maven version (what the plugin line says, what JitPack serves, the jar names:
 * `X.Y.Z`; the releases up to `v0.2.0-alpha.4` carry the `v` there too) (ADR-0037). The one place that derives it.
 */
fun goVersionOf(maven: String): String = "v" + maven.removePrefix("v")

/**
 * The Maven version (JitPack coordinates, jar names, toolchain identity) that a pin names (ADR-0037, P-95): the releases below `0.13.0-alpha` are tagged `vX.Y.Z`, so `0.9.0` and
 * `v0.9.0` both mean `v0.9.0`; from `0.13.0-alpha` on the tag has no `v`, so `v0.13.0-alpha` and `0.13.0-alpha` both mean `0.13.0-alpha`. SemVer precedence, no network. The dry
 * versions (`0.0.0-dry.1`, the release dry run publishes them to a local repository as written) are never prefixed.
 */
fun mavenVersionOf(pin: String): String {
    val bare = pin.removePrefix("v")
    if (bare.contains("-dry.")) return bare
    // the version of this build is exact, whatever its number: a tree that is not bumped yet (`0.12.0-alpha` as built, JitPack has `v0.12.0-alpha`) pins and runs itself
    if (bare == GOKT_VERSION.removePrefix("v")) return GOKT_VERSION
    return if (compareGoVersions(bare, FIRST_UNPREFIXED_VERSION) < 0) "v$bare" else bare
}

/** The first release of the tag scheme without `v` (ADR-0037). */
const val FIRST_UNPREFIXED_VERSION = "0.13.0-alpha"

/** The Go version of this `gokt` (`gokt --version`, `go install ...gokt@`); [GOKT_VERSION] is its Maven version. */
val GOKT_GO_VERSION: String = goVersionOf(GOKT_VERSION)

/** The version the commands of this directory use: the one the project pins, else the version of this `gokt`. */
fun versionFor(cwd: String): String {
    // a project without a go.mod (P-178) still pins its version: the JVM compiler of that version says what is wrong
    // the root of a workspace pins the version of all its projects (P-172)
    val root = findProjectDir(cwd) ?: findWorkspaceRoot(cwd) ?: return GOKT_VERSION
    return pinnedVersion(root) ?: GOKT_VERSION
}
