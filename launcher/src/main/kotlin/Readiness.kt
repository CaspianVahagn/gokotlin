import go.os.FileMode
import go.os.chmod
import go.path.filepath.join

/** How bad a finding of the readiness check is: `OK` nothing to do, `INFO` a note (an optional file is missing), `WARN` works but is off, `ERROR` will not build. */
enum class Level { OK, INFO, WARN, ERROR }

/**
 * A change that `gokt doctor --fix` can make without asking more than "fix?" (P-102c): [kind] is `rt` (`go get ...rt@<arg>`), `plugin` (the version line of `build.gradle.kts`),
 * `gradle-properties` (the configuration cache line), `gradlew` (the executable bit) or `stubs` ([arg] `gradle` runs `./gradlew goktStubs`, `gokt` the compiler's `bind`).
 */
class Fix(val kind: String, val label: String, val arg: String)

/** One line of the readiness check: what was looked at, what was found, and the fix when there is a safe one ([hint] says what to do otherwise). */
class Finding(val level: Level, val what: String, val message: String, val hint: String = "", val fix: Fix? = null)

/** What the checks need from the machine, so that a test can pass its own: the `go env GOVERSION` text, the major version of the JDK that gokt uses, the version of this gokt. */
class ReadinessEnv(val goVersion: String?, val jdkMajor: Int?, val launcherVersion: String)

const val RT_MODULE = "github.com/CaspianVahagn/gokotlin/rt"
private const val PLUGIN_ID = "io.github.caspianvahagn.gokotlin"
private const val CONFIG_CACHE_LINE = "org.gradle.configuration-cache=true"

/**
 * The Gradle versions that Kotlin Gradle Plugin 2.5.0 fully supports, 8.14 to 9.8.1 (kotlinlang.org/docs/gradle-configure-project.html; docs/dev-setup.md). The hints name
 * [GRADLE_SUGGESTED], the version of the wrapper of this repository and of `gokt init`, which is the tested one.
 */
private const val GRADLE_MIN = "8.14"
private const val GRADLE_MAX = "9.8"
private const val GRADLE_SUGGESTED = "9.5.0"

/** The numbers of a version text `25.0.1+9`, `temurin-25`, `go1.26.2`, `v0.2.0-alpha.7` up to the first non-number group: `25.0.1`, `25`, `1.26.2`, `0.2.0`. */
fun versionNumbers(text: String): String {
    var start = -1
    var i = 0
    while (i < text.length) {
        if (text[i] in '0'..'9' && (i == 0 || text[i - 1] !in '0'..'9')) {
            // a number group that is part of a word (`go1.26`, `temurin-25`) starts the version; keep the first one
            start = i
            break
        }
        i++
    }
    if (start < 0) return ""
    var end = start
    while (end < text.length && (text[end] in '0'..'9' || text[end] == '.')) end++
    return text.substring(start, end).trimEnd('.')
}

private fun numbersOf(version: String): List<Int> {
    val out = ArrayList<Int>()
    for (part in versionNumbers(version).split(".")) out.add(part.toIntOrNull() ?: 0)
    return out
}

/** The `major` part of [version] text, 0 when there is no number. */
fun majorOf(version: String): Int = numbersOf(version).firstOrNull() ?: 0

/** Compares two release versions (`v0.2.0-alpha.7` < `v0.2.0` < `v0.10.0`): numbers first, then a pre-release is older than the release, then the pre-release text. Negative, 0, positive. */
fun compareVersions(a: String, b: String): Int {
    val x = numbersOf(a)
    val y = numbersOf(b)
    var i = 0
    while (i < x.size || i < y.size) {
        val p = x.getOrNull(i) ?: 0
        val q = y.getOrNull(i) ?: 0
        if (p != q) return if (p < q) -1 else 1
        i++
    }
    val pa = preRelease(a)
    val pb = preRelease(b)
    if (pa == pb) return 0
    if (pa.isEmpty()) return 1
    if (pb.isEmpty()) return -1
    return comparePre(pa, pb)
}

private fun preRelease(v: String): String {
    val dash = v.indexOf('-')
    return if (dash < 0) "" else v.substring(dash + 1)
}

/** `alpha.7` vs `alpha.10`: dot separated parts, numbers by value. */
private fun comparePre(a: String, b: String): Int {
    val x = a.split(".")
    val y = b.split(".")
    var i = 0
    while (i < x.size && i < y.size) {
        val p = x[i].toIntOrNull()
        val q = y[i].toIntOrNull()
        if (p != null && q != null) {
            if (p != q) return if (p < q) -1 else 1
        } else if (x[i] != y[i]) {
            return if (x[i] < y[i]) -1 else 1
        }
        i++
    }
    return if (x.size == y.size) 0 else if (x.size < y.size) -1 else 1
}

/** The version of `github.com/CaspianVahagn/gokotlin/rt` that `go.mod` requires, or null; [replaced] is true when a `replace` points it at a directory (a checkout, `v0.0.0`). */
class RtRequire(val version: String?, val replaced: Boolean)

fun readRtRequire(goMod: String): RtRequire {
    var version: String? = null
    var replaced = false
    var block = ""
    for (raw in goMod.lines()) {
        val tokens = whiteFields(raw.substringBefore("//").trim())
        var kind = block
        var entry = tokens
        if (block.isNotEmpty()) {
            if (tokens[0] == ")") block = ""
        } else if (tokens.size == 2 && tokens[1] == "(") {
            block = tokens[0]
        } else {
            kind = tokens[0]
            entry = tokens.drop(1)
        }
        if (entry.isEmpty() || entry[0] != RT_MODULE) continue
        if (kind == "replace") replaced = true
        if (kind == "require" && entry.size >= 2) version = entry[1]
    }
    return RtRequire(version, replaced)
}

/** The tools of a `mise.toml` (`[tools]` table, `java = "temurin-25"`) or a `.tool-versions` file (`java temurin-25`) as name -> version text. */
fun readToolPins(root: String): Map<String, String> {
    val pins = HashMap<String, String>()
    val mise = join(root, "mise.toml")
    if (isFile(mise)) {
        var inTools = false
        for (raw in readText(mise).lines()) {
            val line = raw.substringBefore("#").trim()
            if (line.startsWith("[")) {
                inTools = line == "[tools]"
                continue
            }
            val eq = line.indexOf('=')
            if (!inTools || eq <= 0) continue
            val name = line.substring(0, eq).trim().trim('"')
            val value = line.substring(eq + 1).trim().trim('"', '[', ']', ' ').substringBefore("\"")
            if (value.isNotEmpty()) pins[name] = value
        }
    }
    val asdf = join(root, ".tool-versions")
    if (isFile(asdf)) {
        for (raw in readText(asdf).lines()) {
            val parts = raw.substringBefore("#").trim().replace("\t", " ").split(" ").filter { it.isNotEmpty() }
            if (parts.size >= 2 && !pins.containsKey(parts[0])) pins[parts[0]] = parts[1]
        }
    }
    return pins
}

/** The Gradle version of `gradle/wrapper/gradle-wrapper.properties` (`distributionUrl=.../gradle-9.5.0-bin.zip`), or null. */
fun wrapperVersion(root: String): String? {
    val file = join(root, "gradle", "wrapper", "gradle-wrapper.properties")
    if (!isFile(file)) return null
    for (line in readText(file).lines()) {
        if (line.startsWith("distributionUrl")) {
            val name = line.substringAfterLast("/")
            val v = versionNumbers(name.removePrefix("gradle-"))
            return if (v.isEmpty()) null else v
        }
    }
    return null
}

/**
 * The `import go.*` directives of the Kotlin sources below [dir], as the dotted name after `import ` (a star import ends with `.*`), without an alias or backticks; sorted, no
 * duplicates. P-303: read with the binder's scan ([scanSource]), so every form of a directive counts (backticks, several lines, `;`), as it does for the binding.
 */
fun goImports(dir: String): List<String> {
    val found = HashSet<String>()
    collectGoImports(dir, found)
    return found.sorted()
}

private fun collectGoImports(dir: String, into: MutableSet<String>) {
    for (name in listNames(dir)) {
        val p = join(dir, name)
        if (isDirectory(p)) {
            collectGoImports(p, into)
        } else if (name.endsWith(".kt")) {
            for (i in scanSource(readText(p)).imports) {
                if (i.names.size > 1 && i.names[0] == "go") into.add(i.names.joinToString(".") + if (i.allUnder) ".*" else "")
            }
        }
    }
}

/**
 * The packages that [bindings] (`build/gokt/bindings`) has a stub for, dotted like an import, with the Kotlin package of the binder ([stubKotlinNames], Q1045): `go/os/exec.kt` is `go.os.exec`, `go/example.com/widgets.kt` is `go.example.com.widgets`, `go/github.com/golang-jwt/jwt/v5.kt` is `go.github.com.golang_jwt.jwt.v5`.
 * The qualifier file of a package (`go/crypto/sha256@qualifier.kt`, P-295) is no package of its own and not listed; [requestedQualifiers] says which packages have one.
 */
fun stubbedPackages(bindings: String): List<String> {
    val out = ArrayList<String>()
    collectStubs(join(bindings, "go"), "", out)
    return out.map { stubKotlinNames(it).joinToString(".") }.sorted()
}

private fun collectStubs(dir: String, prefix: String, into: MutableList<String>) {
    for (name in listNames(dir)) {
        val p = join(dir, name)
        if (isDirectory(p)) collectStubs(p, "$prefix$name/", into) else if (name.endsWith(".kt") && !name.contains("@")) into.add("$prefix${name.removeSuffix(".kt")}")
    }
}

/** P-303: the packages that the stubs in [bindings] were written for as a qualifier ([QUALIFIERS_FILE]), dotted like an import (`crypto/sha256` is `go.crypto.sha256`); sorted. */
fun requestedQualifiers(bindings: String): List<String> {
    val file = join(bindings, QUALIFIERS_FILE)
    if (!isFile(file)) return emptyList()
    return readText(file).lines().filter { it.isNotEmpty() }.map { stubKotlinNames(it).joinToString(".") }.sorted()
}

/**
 * P-303: the imports among [imports] that name a stubbed package itself (`import go.crypto.sha256`, no `.*`: the package as a qualifier, ADR-0051) while the stubs were not
 * written for that import ([qualifiers], [requestedQualifiers]): the qualifier resolves after the stubs are written again.
 */
fun staleQualifierImports(imports: List<String>, stubbed: List<String>, qualifiers: List<String>): List<String> =
    imports.filter { it in stubbed && it !in qualifiers }

/** The imports among [imports] that no stub of [stubbed] covers: `go.strings.fields` is covered by `go.strings`, `go.os.exec.command` by `go.os.exec`. */
fun uncoveredImports(imports: List<String>, stubbed: List<String>): List<String> {
    val out = ArrayList<String>()
    for (i in imports) {
        var covered = false
        for (s in stubbed) if (i == s || i.startsWith("$s.")) covered = true
        if (!covered) out.add(i)
    }
    return out
}

private fun hasWrapper(root: String): Boolean = isFile(join(gradleRootFor(root), "gradlew"))

/** True when [root] has a Gradle build script (`build.gradle.kts` or `build.gradle`). */
private fun hasGradleBuild(root: String): Boolean = isFile(join(root, "build.gradle.kts")) || isFile(join(root, "build.gradle"))

/** True when [file] has an executable bit (Windows has none: always true there). */
private fun isExecutable(file: String): Boolean {
    if (go.runtime.GOOS == "windows") return true
    val info = go.os.statResult(file).getOrNull() ?: return false
    return (info.mode().toInt() and 73) != 0 // 0111
}

/** The `go.mod`: `rt` against the version of the project. [expected] is the version the build file pins (else the one of this gokt). */
private fun checkRt(root: String, expected: String, out: MutableList<Finding>) {
    val goMod = join(root, "go.mod")
    if (!isFile(goMod)) {
        out.add(Finding(Level.ERROR, "go.mod", "no go.mod in $root", "gokt init creates a project"))
        return
    }
    val rt = readRtRequire(readText(goMod))
    if (rt.replaced) {
        out.add(Finding(Level.OK, "rt", "go.mod replaces $RT_MODULE with a local checkout (version ${rt.version ?: "none"} is not used)"))
    } else if (rt.version == null) {
        out.add(Finding(Level.WARN, "rt", "go.mod does not require $RT_MODULE: generated code imports it", "go get $RT_MODULE@${goVersionOf(expected)}", Fix("rt", "go get $RT_MODULE@${goVersionOf(expected)}", goVersionOf(expected))))
    } else if (goVersionOf(rt.version) != goVersionOf(expected)) {
        out.add(Finding(Level.WARN, "rt", "go.mod requires $RT_MODULE ${rt.version}, gokotlin is $expected", "go get $RT_MODULE@${goVersionOf(expected)}", Fix("rt", "go get $RT_MODULE@${goVersionOf(expected)}", goVersionOf(expected))))
    } else {
        out.add(Finding(Level.OK, "rt", "go.mod requires $RT_MODULE ${rt.version}"))
    }
}

private fun checkConfig(root: String, out: MutableList<Finding>) {
    val file = join(root, "gokt.yaml")
    if (!isFile(file)) {
        out.add(Finding(Level.INFO, "gokt.yaml", "none: the defaults apply (sources in src/main/kotlin)"))
        return
    }
    // P-747: a file that a build would stop at (an unknown key) is no `present`
    try {
        GoktYaml.load(root)
        out.add(Finding(Level.OK, "gokt.yaml", "present"))
    } catch (e: GoktYamlException) {
        out.add(Finding(Level.ERROR, "gokt.yaml", e.message ?: "cannot be read", "correct that line: gokt build stops at it"))
    }
}

private val includeBuildLine = go.regexp.mustCompile("""includeBuild\(\s*"([^"]*gradle-plugin)/?"\s*\)""")

/** The directory of an included build of the gokotlin plugin (`includeBuild("<checkout>/gradle-plugin")`) in the settings of the build at [buildRoot]; null when there is none. */
fun includedPluginBuild(buildRoot: String): String? {
    val m = includeBuildLine.findStringSubmatch(settingsTextOf(buildRoot) ?: return null)
    return if (m.size >= 2) m[1] else null
}

private fun checkPlugin(root: String, launcherVersion: String, out: MutableList<Finding>): String {
    val pinned = pinnedVersion(root)
    val file = join(root, "build.gradle.kts")
    if (!isFile(file)) {
        out.add(Finding(Level.INFO, "plugin", "no build.gradle.kts: gokt runs without Gradle, with its own version $launcherVersion"))
        return launcherVersion
    }
    if (pinned == null) {
        // a local setup (gokt init --local-rt, P-169 workspaces too): the plugin is an included build of a checkout and has no version to compare (P-172)
        val local = includedPluginBuild(gradleRootFor(root))
        if (local != null) {
            out.add(Finding(Level.INFO, "plugin", "the gokotlin Gradle plugin is the included build $local (a local checkout): no version to compare"))
            return launcherVersion
        }
        out.add(Finding(Level.WARN, "plugin", "build.gradle.kts has no `id(\"$PLUGIN_ID\") version \"...\"` line", "add `id(\"$PLUGIN_ID\") version \"$launcherVersion\"` to the plugins block"))
        return launcherVersion
    }
    val c = compareVersions(pinned, launcherVersion)
    if (c == 0) {
        out.add(Finding(Level.OK, "plugin", "gokotlin Gradle plugin $pinned"))
    } else if (c < 0) {
        out.add(Finding(Level.WARN, "plugin", "the project uses plugin $pinned, this gokt is $launcherVersion", "set the plugin version to $launcherVersion", Fix("plugin", "build.gradle.kts: plugin version $pinned -> $launcherVersion", launcherVersion)))
    } else {
        out.add(Finding(Level.WARN, "plugin", "the project uses plugin $pinned, newer than this gokt ($launcherVersion): its commands run $pinned", "update gokt (docs/release.md) or lower the plugin version"))
    }
    return pinned
}

private fun checkGradle(project: String, out: MutableList<Finding>) {
    // the wrapper and gradle.properties of a workspace are in the root of the build (P-169)
    val root = gradleRootFor(project)
    if (!hasWrapper(root)) {
        // P-266 (GK-097): a project without a Gradle build runs without Gradle on purpose
        if (hasGradleBuild(root)) out.add(Finding(Level.WARN, "gradle", "no Gradle wrapper (gradlew): the Gradle tasks are not available", "gradle wrapper --gradle-version $GRADLE_SUGGESTED (or copy it from a gokt init project)"))
        else out.add(Finding(Level.INFO, "gradle", "no Gradle wrapper (gokt runs without Gradle)"))
        return
    }
    val gradlew = join(root, "gradlew")
    if (!isExecutable(gradlew)) {
        out.add(Finding(Level.ERROR, "gradle", "gradlew is not executable", "chmod +x gradlew", Fix("gradlew", "chmod +x gradlew", gradlew)))
    } else {
        val v = wrapperVersion(root)
        if (v == null) {
            out.add(Finding(Level.WARN, "gradle", "gradlew is there but gradle/wrapper/gradle-wrapper.properties has no distributionUrl", "./gradlew wrapper --gradle-version $GRADLE_SUGGESTED"))
        } else if (compareVersions(v, GRADLE_MIN) < 0 || compareVersions(v, "$GRADLE_MAX.99") > 0) {
            out.add(Finding(Level.WARN, "gradle", "wrapper Gradle $v: the Kotlin Gradle plugin of gokotlin supports Gradle $GRADLE_MIN to $GRADLE_MAX", "./gradlew wrapper --gradle-version $GRADLE_SUGGESTED"))
        } else {
            out.add(Finding(Level.OK, "gradle", "wrapper Gradle $v"))
        }
    }
    val props = join(root, "gradle.properties")
    val text = if (isFile(props)) readText(props) else ""
    var on = false
    for (raw in text.lines()) if (raw.trim().replace(" ", "") == CONFIG_CACHE_LINE) on = true
    if (on) out.add(Finding(Level.OK, "gradle.properties", "configuration cache is on"))
    else out.add(Finding(Level.WARN, "gradle.properties", "the configuration cache is not on: Gradle prints a hint on every run", "add $CONFIG_CACHE_LINE to gradle.properties", Fix("gradle-properties", "gradle.properties: $CONFIG_CACHE_LINE", props)))
}

private fun checkTools(root: String, env: ReadinessEnv, out: MutableList<Finding>) {
    val pins = readToolPins(root)
    if (pins.isEmpty()) {
        out.add(Finding(Level.INFO, "mise", "no mise.toml / .tool-versions: no tool versions are pinned"))
        return
    }
    val java = pins["java"]
    if (java != null) {
        val major = majorOf(java)
        val found = env.jdkMajor
        if (major < REQUIRED_JAVA) out.add(Finding(Level.WARN, "mise java", "pins java $java, gokotlin needs JDK $REQUIRED_JAVA or newer", "mise use java@temurin-$REQUIRED_JAVA"))
        else if (found != null && found != major) out.add(Finding(Level.WARN, "mise java", "pins java $java, gokt uses JDK $found", "mise install (activate mise in this shell), or gokt jdk --choose"))
        else out.add(Finding(Level.OK, "mise java", "pins java $java"))
    }
    val gradle = pins["gradle"]
    if (gradle != null) {
        val wrapper = wrapperVersion(gradleRootFor(root))
        val pinned = versionNumbers(gradle)
        if (wrapper != null && pinned != "" && !wrapper.startsWith(pinned) && !pinned.startsWith(wrapper)) {
            out.add(Finding(Level.WARN, "mise gradle", "pins gradle $gradle, the wrapper is $wrapper", "mise use gradle@$wrapper, or ./gradlew wrapper --gradle-version ${versionNumbers(gradle)}"))
        } else {
            out.add(Finding(Level.OK, "mise gradle", "pins gradle $gradle"))
        }
    }
    val go = pins["go"]
    if (go != null) {
        val have = env.goVersion
        if (have == null) out.add(Finding(Level.WARN, "mise go", "pins go $go, no Go on PATH", "mise install (activate mise in this shell)"))
        else if (!versionNumbers(have).startsWith(versionNumbers(go))) out.add(Finding(Level.WARN, "mise go", "pins go $go, PATH has $have", "mise install (activate mise in this shell)"))
        else out.add(Finding(Level.OK, "mise go", "pins go $go"))
    }
}

private fun checkGo(env: ReadinessEnv, out: MutableList<Finding>) {
    val v = env.goVersion
    if (v == null) {
        out.add(Finding(Level.ERROR, "go", "not on PATH", "install Go 1.26 or newer (https://go.dev/dl/)"))
    } else if (goMinor(v) < 26) {
        out.add(Finding(Level.ERROR, "go", "$v is too old: gokotlin needs Go 1.26 or newer", "install Go 1.26 or newer (https://go.dev/dl/)"))
    } else {
        out.add(Finding(Level.OK, "go", v))
    }
}

private fun checkStubs(root: String, out: MutableList<Finding>) {
    val config = join(root, "gokt.yaml")
    var source = "src/main/kotlin"
    if (isFile(config)) {
        for (raw in readText(config).lines()) {
            val line = raw.trim()
            if (line.startsWith("source:")) source = line.removePrefix("source:").trim().trim('"', '\'')
        }
    }
    val imports = goImports(join(root, source))
    if (imports.isEmpty()) {
        out.add(Finding(Level.OK, "stubs", "no `import go.*` in $source: none needed"))
        return
    }
    val bindings = join(root, "build", "gokt", "bindings")
    val stubbed = stubbedPackages(bindings)
    val missing = uncoveredImports(imports, stubbed) + staleQualifierImports(imports, stubbed, requestedQualifiers(bindings)).map { "$it (as a qualifier)" }
    val how = if (hasWrapper(root) && pinnedVersion(root) != null) "gradle" else "gokt"
    val run = if (how == "gradle") "./gradlew goktStubs" else "gokt bind"
    if (stubbed.isEmpty()) {
        // P-266 (GK-097): the stubs serve the IDE only; a project with neither a Gradle build nor an IDE project does not need them
        if (hasGradleBuild(root) || isDirectory(join(root, ".idea"))) out.add(Finding(Level.WARN, "stubs", "no stubs in build/gokt/bindings, the sources import ${imports.size} Go names", run, Fix("stubs", run, how)))
        else out.add(Finding(Level.INFO, "stubs", "no stubs in build/gokt/bindings, the sources import ${imports.size} Go names (only the IDE reads them)", run))
    } else if (missing.isNotEmpty()) {
        out.add(Finding(Level.WARN, "stubs", "stale: no stub for ${missing.take(3).joinToString(", ")}" + if (missing.size > 3) " and ${missing.size - 3} more" else "", run, Fix("stubs", run, how)))
    } else {
        out.add(Finding(Level.OK, "stubs", "up to date for ${imports.size} imports in ${stubbed.size} packages"))
    }
}

/**
 * The readiness of the project at [root] (P-102c): Go, `go.mod` and its `rt` version against the version of the plugin, `gokt.yaml`, the Gradle wrapper (present, executable, a
 * version the Kotlin Gradle plugin supports), `gradle.properties` (configuration cache), the plugin line of `build.gradle.kts` against this gokt, the tool pins of `mise.toml` /
 * `.tool-versions` against what is found, and the stubs against the `import go.*` lines of the sources. Findings come in a fixed order.
 */
fun checkProject(root: String, env: ReadinessEnv): List<Finding> {
    val out = ArrayList<Finding>()
    checkGo(env, out)
    val expected = checkPlugin(root, env.launcherVersion, out)
    checkRt(root, expected, out)
    checkConfig(root, out)
    checkGradle(root, out)
    checkTools(root, env, out)
    checkStubs(root, out)
    return out
}

/**
 * The readiness of the root of a workspace at [root] (P-172): Go, the plugin version that the root declares for all projects, the Gradle wrapper and `gradle.properties` of the build,
 * the tool pins. The projects are checked on their own ([projectSummaries]).
 */
fun checkWorkspace(root: String, env: ReadinessEnv): List<Finding> {
    val out = ArrayList<Finding>()
    checkGo(env, out)
    checkPlugin(root, env.launcherVersion, out)
    checkGradle(root, out)
    checkTools(root, env, out)
    return out
}

/**
 * One line per project of the workspace at [root] (P-172): `ok ready`, or the worst level of its readiness ([checkProject]) with the number of problems and the first one; the findings
 * that are the root's ([rootFindings]: Go, the wrapper, the plugin of the root) are not repeated. `gokt doctor` in the project shows them all and fixes them.
 */
fun projectSummaries(root: String, env: ReadinessEnv, rootFindings: List<Finding>): List<Finding> {
    val out = ArrayList<Finding>()
    for (p in includedProjects(root)) {
        val own = checkProject(join(root, p), env).filter { f -> rootFindings.none { it.what == f.what && it.message == f.message } }
        val problems = own.filter { it.level == Level.WARN || it.level == Level.ERROR }
        if (problems.isEmpty()) {
            out.add(Finding(Level.OK, p, "ready"))
            continue
        }
        val level = if (problems.any { it.level == Level.ERROR }) Level.ERROR else Level.WARN
        val first = problems[0]
        val more = if (problems.size > 1) " (and ${problems.size - 1} more)" else ""
        out.add(Finding(level, p, "${first.what}: ${first.message}$more", "gokt doctor in $p/ shows ${if (problems.size == 1) "it" else "them"}" + if (own.any { it.fix != null }) " and fixes what is safe" else ""))
    }
    return out
}

/** True when [findings] hold something that is not fine. */
fun hasProblems(findings: List<Finding>): Boolean = findings.any { it.level == Level.WARN || it.level == Level.ERROR }

/**
 * Applies [fix] to the project at [root]; [run] runs a command (name, arguments, directory) and returns its exit code, `gokt` as the name is the JVM compiler of this launcher.
 * Returns an error message, or null when it worked. Only the files and commands the finding named are touched.
 */
fun applyFix(root: String, fix: Fix, run: (String, List<String>, String) -> Int): String? {
    when (fix.kind) {
        "rt" -> {
            val code = run("go", listOf("get", "$RT_MODULE@${fix.arg}"), root)
            return if (code == 0) null else "go get $RT_MODULE@${fix.arg} failed (exit $code)"
        }
        "plugin" -> {
            // a project of a workspace has no version line: the one of the root of the build is changed (P-169)
            for (file in listOf(join(root, "build.gradle.kts"), join(gradleRootFor(root), "build.gradle.kts"))) {
                val updated = if (isFile(file)) withPluginVersion(readText(file), fix.arg) else null
                if (updated != null) {
                    writeText(file, updated)
                    return null
                }
            }
            return "no plugin line to change in build.gradle.kts"
        }
        "gradle-properties" -> {
            val file = fix.arg
            val text = if (isFile(file)) readText(file) else ""
            val lines = ArrayList<String>()
            var replaced = false
            for (raw in text.lines()) {
                val key = raw.trim().replace(" ", "").substringBefore("=")
                if (key == "org.gradle.configuration-cache") {
                    lines.add(CONFIG_CACHE_LINE)
                    replaced = true
                } else {
                    lines.add(raw)
                }
            }
            while (lines.isNotEmpty() && lines[lines.size - 1].isEmpty()) lines.removeAt(lines.size - 1)
            if (!replaced) lines.add(CONFIG_CACHE_LINE)
            writeText(file, lines.joinToString("\n") + "\n")
            return null
        }
        "gradlew" -> {
            chmod(fix.arg, FileMode("755".toInt(8)))
            return null
        }
        "stubs" -> {
            val code = if (fix.arg == "gradle") run(join(gradleRootFor(root), "gradlew"), listOf("goktStubs", "--console=plain"), root) else run("gokt", listOf("bind"), root)
            return if (code == 0) null else "${fix.label} failed (exit $code)"
        }
        else -> return "unknown fix ${fix.kind}"
    }
}

/** [text] of a `build.gradle.kts` with the version of the gokotlin plugin line set to [version] (the Maven version, as it is; ADR-0037); null when there is no such line. */
fun withPluginVersion(text: String, version: String): String? {
    val id = text.indexOf("id(\"$PLUGIN_ID\")")
    if (id < 0) return null
    val keyword = text.indexOf("version", id + 1)
    if (keyword < 0) return null
    val open = text.indexOf("\"", keyword)
    if (open < 0) return null
    val close = text.indexOf("\"", open + 1)
    if (close < 0) return null
    return text.substring(0, open + 1) + version + text.substring(close)
}

/** `ok` / `info` / `warn` / `FAIL`: the status column of a doctor line. */
fun statusOf(level: Level): String = when (level) {
    Level.OK -> "ok"
    Level.INFO -> "--"
    Level.WARN -> "warn"
    Level.ERROR -> "FAIL"
}

/** The short form that is shown before `build` / `run` on a terminal: one line per problem (at most [limit]), then where to go; empty when all is fine. */
fun readinessSummary(findings: List<Finding>, limit: Int = 3): List<String> {
    val problems = findings.filter { it.level == Level.WARN || it.level == Level.ERROR }
    if (problems.isEmpty()) return emptyList()
    val lines = ArrayList<String>()
    for (f in problems.take(limit)) lines.add("${statusOf(f.level)} ${f.what}: ${f.message}")
    if (problems.size > limit) lines.add("... and ${problems.size - limit} more")
    lines.add("gokt doctor shows them, gokt doctor --fix repairs what is safe")
    return lines
}
