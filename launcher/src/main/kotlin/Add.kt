import go.path.filepath.abs
import go.path.filepath.base
import go.path.filepath.clean
import go.path.filepath.join
import go.path.filepath.relResult
import go.regexp.mustCompile

/** `gokt add` arguments (`gokt-jvm add` runs this one too, P-252d). [kind] `app`, `lib` or `dep`; [moveRoot] `--move-root <dir>` (P-174, [MoveRoot]). */
class AddOptions(val kind: String, val names: List<String>, val uses: List<String>, val module: String?, val moveRoot: String? = null)

const val ADD_USAGE = "app <name> [--uses a,b] [--module <go module path>] [--move-root <dir>] | lib <name> [--module <go module path>] [--move-root <dir>] | dep <project> <lib>..."

private val projectName = mustCompile("""^[A-Za-z0-9][A-Za-z0-9_.-]*$""")
private val pluginVersionLine = mustCompile("""id\s*\(\s*"io\.github\.caspianvahagn\.gokotlin"\s*\)\s*version\s*"([^"]+)"""")
private val localPluginBuild = mustCompile("""includeBuild\s*\(\s*"([^"]+)/gradle-plugin"\s*\)""")
private val localGoktHome = mustCompile("""goktHome\s*=\s*file\s*\(\s*"([^"]+)/cli/build/install/gokt"\s*\)""")

private val RESERVED_NAMES = listOf("build", "buildSrc", "gen", "gradle", "src")
private val NOT_A_PACKAGE = listOf(
    "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is", "null", "object", "package", "return", "super", "this", "throw",
    "true", "try", "typealias", "typeof", "val", "var", "when", "while",
    "case", "chan", "const", "default", "defer", "fallthrough", "func", "go", "goto", "import", "map", "range", "select", "struct", "switch", "type",
    "gokotlin", "java", "javax", "kotlin", "main",
)
private const val RT_MODULE_PATH = "github.com/CaspianVahagn/gokotlin/rt"

/** The lowest `go` line of a `go.work` that gokt writes: the Go that gokotlin needs. */
private const val GO_WORK_BASELINE = "1.26"

/** `add app|lib <name> [--uses a,b] [--module m]` / `add dep <project> <lib>...`; null with a message on stderr for a bad command line. */
fun parseAdd(args: List<String>): AddOptions? {
    val positional = mutableListOf<String>()
    val uses = mutableListOf<String>()
    var module: String? = null
    var moveRoot: String? = null
    var i = 0
    while (i < args.size) {
        val a = args[i]
        if (a.startsWith("--")) {
            val name = a.substringBefore("=")
            if (name != "--uses" && name != "--module" && name != "--move-root") {
                note("unknown option '$a' for add")
                return null
            }
            var v: String
            if (a.contains("=")) {
                v = a.substringAfter("=")
            } else {
                val next = args.getOrNull(i + 1)
                if (next == null || next.startsWith("--")) {
                    note("$name needs a value")
                    return null
                }
                v = next
                i++
            }
            if (name == "--module") {
                module = v
            } else if (name == "--move-root") {
                moveRoot = BuildFiles.normalizeDir(v)
            } else {
                for (u in v.split(",")) {
                    val t = u.trim()
                    if (t.isNotEmpty() && t !in uses) uses.add(t)
                }
            }
        } else {
            positional.add(a)
        }
        i++
    }
    val kind = positional.firstOrNull()
    if (kind != "app" && kind != "lib" && kind != "dep") {
        note("add needs app <name>, lib <name> or dep <project> <lib>...")
        return null
    }
    val names = positional.drop(1)
    if (kind == "dep") {
        if (names.size < 2) {
            note("add dep needs a project and at least one library: gokt add dep <project> <lib>...")
            return null
        }
        if (uses.isNotEmpty() || module != null || moveRoot != null) {
            note("--uses, --module and --move-root are for gokt add app|lib")
            return null
        }
    } else {
        if (names.size != 1) {
            note("add $kind takes one name" + if (names.isEmpty()) "" else ", got ${names.joinToString(" ")}")
            return null
        }
        if (kind == "lib" && uses.isNotEmpty()) {
            note("--uses is for gokt add app: a library lists no path: dependencies (ADR-0045), the apps that use it do")
            return null
        }
    }
    return AddOptions(kind, names, uses, module, moveRoot)
}

private fun readIfExists(path: String): String = if (isFile(path)) readText(path) else ""

/** [name] as a Go identifier (the `program:` of an app, the Kotlin package of a library). */
fun goIdentOf(name: String): String {
    val sb = StringBuilder()
    for (c in name) sb.append(if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_') c else '_')
    val s = sb.toString()
    return if (s.isNotEmpty() && s[0] >= '0' && s[0] <= '9') "_$s" else s
}

fun projectNameProblem(name: String, library: Boolean): String? {
    if (!projectName.matchString(name) || name.endsWith(".") || name.contains("..")) {
        return "'$name' is not a project name: letters, digits, '-', '_' and '.', starting with a letter or digit (it names the directory, the Gradle project and the end of the Go module path)"
    }
    if (name in RESERVED_NAMES) return "'$name' is a directory of the build (${RESERVED_NAMES.joinToString(", ")}): pick another name"
    if (library && goIdentOf(name) in NOT_A_PACKAGE) return "'$name' cannot be a library: its Kotlin package would be '${goIdentOf(name)}', a keyword or a reserved package: pick another name"
    return null
}

/** The directory with `settings.gradle.kts`: [start] or its nearest parent; null with a message when there is none, or a Groovy one is nearer. */
private fun gradleRootOf(start: String): String? {
    var d = clean(abs(start))
    while (true) {
        if (isFile(join(d, "settings.gradle.kts"))) return d
        if (isFile(join(d, "settings.gradle"))) {
            note("${join(d, "settings.gradle")} is a Groovy build script: gokt add edits settings.gradle.kts only")
            return null
        }
        val up = parentOf(d)
        if (up == d) break
        d = up
    }
    note("no settings.gradle.kts in ${clean(abs(start))} or above: gokt add adds a project to a Gradle build (gokt init --workspace <dir> makes one, so does gokt init <dir>)")
    return null
}

private fun collectKotlinFiles(dir: String, rel: String, into: MutableList<String>) {
    for (name in listNames(dir)) {
        val p = join(dir, name)
        val r = "$rel/$name"
        if (isDirectory(p)) collectKotlinFiles(p, r, into) else if (name.endsWith(".kt")) into.add(r)
    }
}

/**
 * The relative path of the first `.kt` file of the project [dir] that declares `fun main`, or null for a library. P-206 (Q553): the text rule [mainDeclaredIn] (`suspend`,
 * annotated, indented, over several lines; not in comments or strings), which agrees with the parse of `gokt build` on the corpus `tests/main-detection`.
 */
fun mainFileOf(dir: String): String? {
    val source = BuildFiles.configSource(readIfExists(join(dir, "gokt.yaml")))
    if (!isDirectory(join(dir, source))) return null
    val files = mutableListOf<String>()
    collectKotlinFiles(join(dir, source), source, files)
    for (f in files.sorted()) if (mainDeclaredIn(readText(join(dir, f)))) return f
    return null
}

private fun projectDirOf(root: String, name: String): String = if (name == ".") root else join(root, name)

private fun libraryProblem(root: String, lib: String): String? {
    if (lib != ".") {
        val p = projectNameProblem(lib, false)
        if (p != null) return p
    }
    val dir = projectDirOf(root, lib)
    val label = if (lib == ".") "the root project" else lib
    if (!isFile(join(dir, "go.mod"))) return "$label is not a gokotlin project of this build: $dir has no go.mod"
    val main = mainFileOf(dir)
    if (main != null) return "$label is a program ($main declares fun main): a dependency must be a library"
    return null
}

private fun dependencyPath(project: String, lib: String): String = if (project == ".") "./$lib" else if (lib == ".") ".." else "../$lib"

private fun goModWords(line: String): List<String> = line.replace("\t", " ").split(" ").filter { it.isNotEmpty() }

fun rtRequireOf(text: String): String? {
    var block = false
    for (raw in text.split("\n")) {
        val line = raw.substringBefore("//").trim()
        if (block) {
            if (line == ")") {
                block = false
                continue
            }
            val w = goModWords(line)
            if (w.size >= 2 && w[0] == RT_MODULE_PATH) return w[1]
            continue
        }
        if (line == "require (") {
            block = true
            continue
        }
        val w = goModWords(line)
        if (w.size >= 3 && w[0] == "require" && w[1] == RT_MODULE_PATH) return w[2]
    }
    return null
}

fun rtReplaceOf(text: String): String {
    var block = false
    for (raw in text.split("\n")) {
        var line = raw.substringBefore("//").trim()
        if (block) {
            if (line == ")") {
                block = false
                continue
            }
        } else if (line == "replace (") {
            block = true
            continue
        } else if (line.startsWith("replace ")) {
            line = line.substring(8).trim()
        } else {
            continue
        }
        if (!line.startsWith(RT_MODULE_PATH) || !line.contains("=>")) continue
        val left = line.substringBefore("=>").trim()
        var right = line.substringAfter("=>").trim()
        if (right.startsWith("./")) right = "../" + right.substring(2) else if (right.startsWith("../")) right = "../$right"
        return "\nreplace $left => $right"
    }
    return ""
}

private fun moduleLineOf(text: String): String? {
    for (raw in text.split("\n")) {
        val line = raw.substringBefore("//").trim()
        if (line.startsWith("module ")) {
            val m = line.substring(7).trim().trim('"')
            return if (m.isEmpty()) null else m
        }
    }
    return null
}

private fun modulePrefixOf(root: String): String {
    val own = moduleLineOf(readIfExists(join(root, "go.mod")))
    if (own != null) return own
    for (raw in readIfExists(join(root, "gradle.properties")).split("\n")) {
        val line = raw.trim()
        if (!line.startsWith("gokt.modulePrefix")) continue
        val rest = line.substring("gokt.modulePrefix".length).trim()
        if (rest.startsWith("=") || rest.startsWith(":")) {
            val v = rest.substring(1).trim()
            if (v.isNotEmpty()) return v
        }
    }
    return "example.com/" + deriveModulePart(base(root))
}

/** How the build at a root gets gokotlin: the version, the local checkout or published artifacts, whether the root declares the plugin. */
private class BuildSetup(val repo: String?, val version: String, val rtVersion: String, val rtReplace: String, val pluginShared: Boolean, val repositories: Boolean, val mavenLocal: Boolean)

private fun setupOf(root: String): BuildSetup {
    val settings = readIfExists(join(root, "settings.gradle.kts"))
    val build = readIfExists(join(root, "build.gradle.kts"))
    val goMod = readIfExists(join(root, "go.mod"))
    // the checkout that the settings include the plugin from, or that the root project takes its compiler from (gokt init --local-rt writes both)
    var repo: String? = null
    for (m in listOf(localPluginBuild.findStringSubmatch(settings), localGoktHome.findStringSubmatch(build))) {
        if (repo == null && m.size >= 2 && isFile(join(m[1], "rt", "go.mod"))) repo = m[1]
    }
    val pin = pluginVersionLine.findStringSubmatch(build)
    val pinned = if (pin.size >= 2) mavenVersionOf(pin[1]) else null
    val required = rtRequireOf(goMod)
    // `version` is the Maven version of the plugin line, as pinned; `rtVersion` the Go version that go.mod requires, which a new project takes over (ADR-0037); the Maven version
    // of a go.mod that requires rt without a pin has no `v`
    val rtRequired = if (required != null && required != "v0.0.0") required else null
    val version = pinned ?: rtRequired?.let { mavenVersionOf(it) } ?: GOKT_VERSION
    val rtVersion = rtRequired ?: goVersionOf(version)
    val catalog = readIfExists(join(root, "gradle", "libs.versions.toml"))
    val shared = repo != null || build.contains(BuildFiles.PLUGIN_ID) || (catalog.contains(BuildFiles.PLUGIN_ID) && build.contains("libs.plugins"))
    return BuildSetup(repo, version, rtVersion, rtReplaceOf(goMod), shared, !settings.contains("dependencyResolutionManagement"), build.contains("mavenLocal()") || settings.contains("mavenLocal()"))
}

/** `gokt add` (P-169, P-170; also `gokt-jvm add`, P-252d). Returns the exit code. */
fun runAdd(o: AddOptions, cwd: String): Int {
    val root = gradleRootOf(cwd) ?: return 1
    val settings = readIfExists(join(root, "settings.gradle.kts"))
    val own = findProjectRoot(cwd)
    val rel = if (own == null || own == root) null else relResult(root, own).getOrNull()?.replace("\\", "/")
    if (rel != null && rel != ".." && !rel.startsWith("../")) {
        if (!settings.contains("\"$rel\"") && !settings.contains("\":${rel.replace("/", ":")}\"")) {
            note("$own is not a project of the Gradle build in $root (its settings.gradle.kts does not include \"$rel\"): run gokt add in the build that $rel belongs to")
            return 1
        }
    }
    return if (o.kind == "dep") addDependency(o, root) else addProject(o, root, settings)
}

private fun addProject(o: AddOptions, root: String, settings: String): Int {
    val name = o.names[0]
    val app = o.kind == "app"
    val bad = projectNameProblem(name, !app)
    if (bad != null) {
        note(bad)
        return 2
    }
    val dir = join(root, name)
    val moveDir = o.moveRoot
    if (moveDir != null) {
        val badDir = projectNameProblem(moveDir, false)
        if (badDir != null) {
            note("--move-root: $badDir")
            return 2
        }
        if (moveDir == name) {
            note("--move-root $moveDir: the root project and the new project need different directories")
            return 2
        }
    }
    if (exists(dir)) {
        note("$name exists in $root: pick another name (gokt add dep <project> <lib> adds a dependency to an existing project)")
        return 1
    }
    // P-174: the move of the root project, computed before anything is written
    var plan: MovePlan? = null
    if (moveDir != null) {
        if ("." in o.uses) {
            note("--uses .: with --move-root the root project is $moveDir/, name it: --uses $moveDir")
            return 1
        }
        val (p, problem) = MoveRoot.plan(root, moveDir, moduleLineOf(readIfExists(join(root, "go.mod"))) ?: "")
        if (problem != null) {
            note(problem)
            note("nothing was written")
            return 1
        }
        plan = p
    }
    // the root project as a library is named by its new directory after the move
    for (lib in o.uses) {
        val p = libraryProblem(root, if (lib == moveDir) "." else lib)
        if (p != null) {
            note("--uses $lib: $p")
            return 1
        }
    }
    val module = o.module ?: (modulePrefixOf(root) + "/" + name)
    if (module.isBlank() || module.any { it.isWhitespace() || it == '"' }) {
        note("'$module' is not a Go module path")
        return 2
    }
    val setup = setupOf(root)

    val movedInclude = if (moveDir != null) BuildFiles.settingsInclude(settings, moveDir) else null
    val settingsEdit = BuildFiles.settingsInclude(movedInclude?.text ?: settings, name)
    val workFile = join(root, "go.work")
    val rootModule = moveDir == null && isFile(join(root, "go.mod"))
    val uses = (if (rootModule) listOf(".") else emptyList()) + (if (moveDir != null) listOf("./$moveDir") else emptyList()) + listOf("./$name")
    val workExists = isFile(workFile)
    val workBefore = if (!workExists) "" else if (moveDir != null) MoveRoot.goWorkMoved(readText(workFile), moveDir) else readText(workFile)
    val workEdit = if (workExists) BuildFiles.goWorkUse(workBefore, uses) else TextEdit(BuildFiles.newGoWork(addTemplate("go.work.tmpl", emptyList()), GO_WORK_BASELINE, uses), true)
    val workMoved = workExists && workBefore != readText(workFile)
    val workAdded = if (workExists) {
        val have = BuildFiles.goWorkUses(workBefore)
        uses.filter { BuildFiles.normalizeDir(it) !in have }
    } else {
        uses
    }
    val problems = mutableListOf<String>()
    val p0 = movedInclude?.problem
    if (p0 != null) problems.add(p0)
    val p1 = settingsEdit.problem
    if (p1 != null) problems.add(p1)
    val p2 = workEdit.problem
    if (p2 != null) problems.add(p2)
    if (problems.isNotEmpty()) {
        for (p in problems) note(p)
        note("nothing was written")
        return 1
    }

    val files = mutableListOf<Pair<String, String>>() // path below root -> content, written in this order
    val vars = mutableListOf("NAME" to name, "MODULE" to module, "PACKAGE" to goIdentOf(name), "RUN" to "$name ", "TASK" to ":$name:")
    val repo = setup.repo
    if (repo != null) {
        vars.add("REPO" to repo)
        vars.add("RT_VERSION" to "v0.0.0")
        vars.add("RT_REPLACE" to "\nreplace $RT_MODULE_PATH => $repo/rt")
        files.add(Pair("$name/build.gradle.kts", addTemplate("build.gradle.kts.local.tmpl", vars)))
    } else {
        vars.add("RT_VERSION" to setup.rtVersion)
        vars.add("RT_REPLACE" to setup.rtReplace)
        val repositories = if (setup.repositories) addTemplate("repositories.gradle.kts.tmpl", listOf("MAVEN_LOCAL" to if (setup.mavenLocal) "    mavenLocal()\n" else "")) else ""
        val pluginVersion = if (setup.pluginShared) "" else " version \"${setup.version}\""
        files.add(Pair("$name/build.gradle.kts", addTemplate("build.gradle.kts.project.tmpl", listOf("PLUGIN_VERSION" to pluginVersion, "REPOSITORIES" to repositories))))
    }
    files.add(Pair("$name/go.mod", addTemplate("go.mod.tmpl", vars).replace("\n\n\n", "\n\n").trimEnd() + "\n"))
    var yaml = addTemplate("gokt.yaml.tmpl", vars)
    if (app) yaml = yaml.replace("# program: genki\n", "program: ${goIdentOf(name)}\n")
    for (lib in o.uses) yaml = BuildFiles.yamlDependency(yaml, dependencyPath(name, lib)).text
    files.add(Pair("$name/gokt.yaml", yaml))
    if (app) {
        files.add(Pair("$name/src/main/kotlin/Main.kt", addTemplate("Main.kt.tmpl", vars)))
        files.add(Pair("$name/src/test/kotlin/MainTest.kt", addTemplate("MainTest.kt.tmpl", vars)))
        for (run in listOf("goktRun", "goktDebug")) {
            val path = ".run/$name-$run.run.xml"
            if (!exists(join(root, path))) files.add(Pair(path, addTemplate("run-$run.xml.tmpl", vars)))
        }
    } else {
        files.add(Pair("$name/src/main/kotlin/${goIdentOf(name)}/Library.kt", addTemplate("Library.kt.tmpl", vars)))
        files.add(Pair("$name/src/test/kotlin/${goIdentOf(name)}/LibraryTest.kt", addTemplate("LibraryTest.kt.tmpl", vars)))
    }
    // P-186: the go line of go.work is the newest go line of the modules it uses (the new project, the moved root project and every other one)
    var newest = GO_WORK_BASELINE
    for (d in BuildFiles.goWorkUses(workEdit.text)) {
        val goMod = if (d == name) files.first { it.first == "$name/go.mod" }.second else if (d == moveDir) readIfExists(join(root, "go.mod")) else readIfExists(join(if (d.startsWith("/")) d else join(root, d), "go.mod"))
        val v = BuildFiles.goDirective(goMod) ?: continue
        if (BuildFiles.compareGoVersions(v, newest) > 0) newest = v
    }
    val goEdit = BuildFiles.goWorkGo(workEdit.text, newest)
    val goBefore = BuildFiles.goDirective(workEdit.text)

    if (plan != null) MoveRoot.apply(root, plan)
    for ((path, text) in files) writeText(join(root, path), text)
    val includedMoved = movedInclude?.changed == true
    if (settingsEdit.changed || includedMoved) writeText(join(root, "settings.gradle.kts"), settingsEdit.text)
    if (workEdit.changed || workMoved || goEdit.changed) writeText(workFile, goEdit.text)

    if (plan != null) {
        println("gokt: moved the root project into $moveDir/: ${plan.moves.joinToString(", ")}")
        println("gokt: rewritten for the move: ${plan.rewritten.joinToString(", ")}")
        println("gokt: the files were moved, not git mv'd: git add -A records the moves as renames")
    }

    val used = if (o.uses.isEmpty()) "" else ", uses " + o.uses.joinToString(", ") { if (it == ".") "the root project" else it }
    println("gokt: created the ${if (app) "app" else "library"} $name in ${join(root, name)}: module $module" + (if (app) ", program ${goIdentOf(name)}" else ", package ${goIdentOf(name)}") + used)
    val included = mutableListOf<String>()
    if (includedMoved) included.add("include(\"$moveDir\")")
    if (settingsEdit.changed) included.add("include(\"$name\")")
    println("gokt: settings.gradle.kts: " + if (included.isNotEmpty()) included.joinToString(", ") else "includes $name already")
    println("gokt: go.work: " + (if (workExists) "" else "created, ") + (if (workMoved) "use . is use ./$moveDir, " else "") + (if (workAdded.isEmpty()) "uses ./$name already" else workAdded.joinToString(", ") { "use $it" }) +
        if (workExists && goEdit.changed) ", go $newest (the newest go line of its modules; it was ${goBefore ?: "missing"})" else "")
    if (!setup.pluginShared) println("gokt: note: the root build.gradle.kts does not declare the gokotlin plugin, so $name/build.gradle.kts names its version; declare it once in the root instead: plugins { id(\"${BuildFiles.PLUGIN_ID}\") version \"${setup.version}\" apply false }")
    if (app) println("gokt: next: ./gradlew :$name:goktRun, or cd $name && gokt run")
    else println("gokt: next: gokt add app <name> --uses $name, or gokt add dep <app> $name")
    return 0
}

private fun addDependency(o: AddOptions, root: String): Int {
    val project = o.names[0]
    val libs = o.names.drop(1).distinct()
    if (project != ".") {
        val bad = projectNameProblem(project, false)
        if (bad != null) {
            note(bad)
            return 2
        }
    }
    val dir = projectDirOf(root, project)
    val label = if (project == ".") "the root project" else project
    if (!isFile(join(dir, "go.mod"))) {
        note("$label is not a gokotlin project of this build: $dir has no go.mod")
        return 1
    }
    if (mainFileOf(dir) == null) {
        note("$label is a library (no fun main): path: dependencies are honoured only in the project that is built (ADR-0045), so list the library in the apps that use $label")
        return 1
    }
    val file = if (project == ".") "gokt.yaml" else "$project/gokt.yaml"
    var yaml = readIfExists(join(dir, "gokt.yaml"))
    val added = mutableListOf<String>()
    for (lib in libs) {
        if (lib == project) {
            note("$label cannot depend on itself")
            return 1
        }
        val p = libraryProblem(root, lib)
        if (p != null) {
            note("$lib: $p")
            return 1
        }
        val edit = BuildFiles.yamlDependency(yaml, dependencyPath(project, lib), file)
        val problem = edit.problem
        if (problem != null) {
            note(problem)
            note("nothing was written")
            return 1
        }
        if (edit.changed) added.add(dependencyPath(project, lib))
        yaml = edit.text
    }
    if (added.isEmpty()) {
        println("gokt: $file lists ${libs.joinToString(", ")} already: nothing to change")
        return 0
    }
    writeText(join(dir, "gokt.yaml"), yaml)
    println("gokt: $file: dependencies: " + added.joinToString(", ") { "- path: $it" })
    return 0
}
