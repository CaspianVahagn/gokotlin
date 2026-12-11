package gokotlin.cli

import gokotlin.driver.SourceFacts
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * `gokt add` arguments (P-169, P-170): [kind] `app`, `lib` or `dep`; [names] the new project (app, lib) or the project and its libraries (dep). [moveRoot] (`--move-root <dir>`, P-174):
 * the root project moves into that directory first ([MoveRoot]).
 */
class AddOptions(val kind: String, val names: List<String>, val uses: List<String>, val module: String?, val moveRoot: String? = null)

/**
 * `gokt add app|lib <name> [--uses a,b] [--module <path>]` and `gokt add dep <project> <lib>...` (P-169, P-170): grows a Gradle build by one gokotlin project, or one project by a
 * dependency. Works in a workspace root (`gokt init --workspace`, no `go.mod`) and in a single project that stays the root project (`gokt init`, or set up by hand): the new project
 * is the directory `<name>/` next to it, with its own `go.mod`, `gokt.yaml` and `build.gradle.kts`.
 *
 * Every edit of a file the user owns (`settings.gradle.kts`, `go.work`, `gokt.yaml`) is a [BuildFiles] function; all of them are computed before anything is written, so a refusal
 * (exit 1) leaves every file unchanged. The native launcher (`launcher/src/main/kotlin/Add.kt`) is a port with the same files and texts (`launcherCheck`).
 */
object Add {
    private val NAME = Regex("[A-Za-z0-9][A-Za-z0-9_.-]*")

    /** Directories of the build that a project must not take. */
    private val RESERVED = listOf("build", "buildSrc", "gen", "gradle", "src")

    /** What the Kotlin package of a library must not be: a Kotlin or Go keyword, or a package that is taken. */
    private val NOT_A_PACKAGE = listOf(
        "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is", "null", "object", "package", "return", "super", "this", "throw",
        "true", "try", "typealias", "typeof", "val", "var", "when", "while",
        "case", "chan", "const", "default", "defer", "fallthrough", "func", "go", "goto", "import", "map", "range", "select", "struct", "switch", "type",
        "gokotlin", "java", "javax", "kotlin", "main",
    )

    const val USAGE = "app <name> [--uses a,b] [--module <go module path>] [--move-root <dir>] | lib <name> [--module <go module path>] [--move-root <dir>] | dep <project> <lib>..."

    /** Parses the arguments after `add`; null with a message on [err] for a bad command line. */
    fun parse(args: List<String>, err: PrintStream = System.err): AddOptions? {
        val positional = ArrayList<String>()
        val uses = ArrayList<String>()
        var module: String? = null
        var moveRoot: String? = null
        var i = 0
        while (i < args.size) {
            val a = args[i]
            if (a.startsWith("--")) {
                val name = a.substringBefore("=")
                if (name != "--uses" && name != "--module" && name != "--move-root") { err.println("gokt: unknown option '$a' for add"); return null }
                val v: String
                if (a.contains("=")) v = a.substringAfter("=") else {
                    val next = args.getOrNull(i + 1)
                    if (next == null || next.startsWith("--")) { err.println("gokt: $name needs a value"); return null }
                    v = next
                    i++
                }
                if (name == "--module") module = v else if (name == "--move-root") moveRoot = BuildFiles.normalizeDir(v) else for (u in v.split(",")) if (u.trim().isNotEmpty() && u.trim() !in uses) uses.add(u.trim())
            } else {
                positional.add(a)
            }
            i++
        }
        val kind = positional.firstOrNull()
        if (kind != "app" && kind != "lib" && kind != "dep") { err.println("gokt: add needs app <name>, lib <name> or dep <project> <lib>..."); return null }
        val names = positional.drop(1)
        if (kind == "dep") {
            if (names.size < 2) { err.println("gokt: add dep needs a project and at least one library: gokt add dep <project> <lib>..."); return null }
            if (uses.isNotEmpty() || module != null || moveRoot != null) { err.println("gokt: --uses, --module and --move-root are for gokt add app|lib"); return null }
        } else {
            if (names.size != 1) { err.println("gokt: add $kind takes one name" + if (names.isEmpty()) "" else ", got ${names.joinToString(" ")}"); return null }
            if (kind == "lib" && uses.isNotEmpty()) { err.println("gokt: --uses is for gokt add app: a library lists no path: dependencies (ADR-0045), the apps that use it do"); return null }
        }
        return AddOptions(kind, names, uses, module, moveRoot)
    }

    private fun read(p: Path): String = if (Files.isRegularFile(p)) Files.readString(p) else ""

    /** A problem with [name] as a project name (the directory, the Gradle project, the last part of the Go module path), or null. A library's name is also its Kotlin package. */
    fun nameProblem(name: String, library: Boolean): String? {
        if (!NAME.matches(name) || name.endsWith(".") || name.contains("..")) {
            return "'$name' is not a project name: letters, digits, '-', '_' and '.', starting with a letter or digit (it names the directory, the Gradle project and the end of the Go module path)"
        }
        if (name in RESERVED) return "'$name' is a directory of the build (${RESERVED.joinToString(", ")}): pick another name"
        if (library && goIdent(name) in NOT_A_PACKAGE) return "'$name' cannot be a library: its Kotlin package would be '${goIdent(name)}', a keyword or a reserved package: pick another name"
        return null
    }

    /** [name] as a Go identifier (the `program:` of an app, the Kotlin package of a library): other characters become `_`, a leading digit gets one. */
    fun goIdent(name: String): String {
        val s = name.map { if (it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_') it else '_' }.joinToString("")
        return if (s.isNotEmpty() && s[0] in '0'..'9') "_$s" else s
    }

    /** The directory with `settings.gradle.kts` (the root of the Gradle build): [start] or its nearest parent; null with a message on [err] when there is none, or a Groovy one is nearer. */
    private fun gradleRoot(start: Path, err: PrintStream): Path? {
        var d: Path? = start.toAbsolutePath().normalize()
        while (d != null) {
            if (Files.isRegularFile(d.resolve("settings.gradle.kts"))) return d
            if (Files.isRegularFile(d.resolve("settings.gradle"))) {
                err.println("gokt: ${d.resolve("settings.gradle")} is a Groovy build script: gokt add edits settings.gradle.kts only")
                return null
            }
            d = d.parent
        }
        err.println("gokt: no settings.gradle.kts in ${start.toAbsolutePath().normalize()} or above: gokt add adds a project to a Gradle build (gokt init --workspace <dir> makes one, so does gokt init <dir>)")
        return null
    }

    /**
     * The relative path of the first `.kt` file below the source directory of the project [dir] that declares `fun main`, or null for a library. P-206 (Q553): read from the parse
     * ([SourceFacts.declaresMain]) as `gokt build` reads it, so a `suspend` or annotated `fun main` makes a program here too; the native `gokt add` (`mainFileOf`) has a text rule
     * that agrees on the corpus `tests/main-detection`.
     */
    fun mainFile(dir: Path): String? {
        val src = dir.resolve(BuildFiles.configSource(read(dir.resolve("gokt.yaml"))))
        if (!Files.isDirectory(src)) return null
        val files = Files.walk(src).use { s -> s.filter { it.toString().endsWith(".kt") && Files.isRegularFile(it) }.map { dir.relativize(it).toString().replace('\\', '/') }.sorted().toList() }
        return files.firstOrNull { SourceFacts.of(Files.readString(dir.resolve(it))).declaresMain }
    }

    /** The directory of the project [name] of the build at [root]: `.` is the root project. */
    private fun projectDir(root: Path, name: String): Path = if (name == ".") root else root.resolve(name)

    /** Why [lib] cannot be a library of another project of the build at [root], or null. */
    private fun libraryProblem(root: Path, lib: String): String? {
        if (lib != ".") nameProblem(lib, false)?.let { return it }
        val dir = projectDir(root, lib)
        if (!Files.isRegularFile(dir.resolve("go.mod"))) return "${if (lib == ".") "the root project" else lib} is not a gokotlin project of this build: $dir has no go.mod"
        mainFile(dir)?.let { return "${if (lib == ".") "the root project" else lib} is a program ($it declares fun main): a dependency must be a library" }
        return null
    }

    /** The `path:` of [lib] as the project [project] lists it (both are names of the build: `.` is the root, the others are directories below it). */
    private fun dependencyPath(project: String, lib: String): String = if (project == ".") "./$lib" else if (lib == ".") ".." else "../$lib"

    // ---- what the build looks like

    private const val RT = "github.com/CaspianVahagn/gokotlin/rt"

    /** The lowest `go` line of a `go.work` that gokt writes: the Go that gokotlin needs. */
    private const val GO_WORK_BASELINE = "1.26"

    /** The version of `rt` that the `go.mod` [text] requires, or null. */
    fun rtRequire(text: String): String? {
        var block = false
        for (raw in text.split("\n")) {
            val line = raw.substringBefore("//").trim()
            if (block) {
                if (line == ")") { block = false; continue }
                val w = line.split(" ", "\t").filter { it.isNotEmpty() }
                if (w.size >= 2 && w[0] == RT) return w[1]
                continue
            }
            if (line == "require (") { block = true; continue }
            val w = line.split(" ", "\t").filter { it.isNotEmpty() }
            if (w.size >= 3 && w[0] == "require" && w[1] == RT) return w[2]
        }
        return null
    }

    /** The `replace` of `rt` in the `go.mod` [text] as a project one directory below needs it (a relative directory gets one more `../`), with its line break in front; empty when there is none. */
    fun rtReplace(text: String): String {
        var block = false
        for (raw in text.split("\n")) {
            var line = raw.substringBefore("//").trim()
            if (block) {
                if (line == ")") { block = false; continue }
            } else if (line == "replace (") {
                block = true
                continue
            } else if (line.startsWith("replace ")) {
                line = line.substring(8).trim()
            } else {
                continue
            }
            if (!line.startsWith(RT) || !line.contains("=>")) continue
            val left = line.substringBefore("=>").trim()
            var right = line.substringAfter("=>").trim()
            if (right.startsWith("./")) right = "../" + right.substring(2) else if (right.startsWith("../")) right = "../$right"
            return "\nreplace $left => $right"
        }
        return ""
    }

    /** The module path of the `go.mod` [text], or null. */
    private fun moduleOf(text: String): String? {
        for (raw in text.split("\n")) {
            val line = raw.substringBefore("//").trim()
            if (line.startsWith("module ")) return line.substring(7).trim().trim('"').ifEmpty { null }
        }
        return null
    }

    /** The Go module path of a new project [name]: `--module`, else `<prefix>/<name>` with the module of the root project, `gokt.modulePrefix` of `gradle.properties`, `example.com/<root directory>`. */
    private fun modulePrefix(root: Path): String {
        moduleOf(read(root.resolve("go.mod")))?.let { return it }
        for (raw in read(root.resolve("gradle.properties")).split("\n")) {
            val line = raw.trim()
            if (!line.startsWith("gokt.modulePrefix")) continue
            val rest = line.substring("gokt.modulePrefix".length).trim()
            if (rest.startsWith("=") || rest.startsWith(":")) rest.substring(1).trim().takeIf { it.isNotEmpty() }?.let { return it }
        }
        return "example.com/" + Init.deriveModulePart(root.fileName?.toString().orEmpty())
    }

    private val PLUGIN_VERSION = Regex("""id\s*\(\s*"io\.github\.caspianvahagn\.gokotlin"\s*\)\s*version\s*"([^"]+)"""")
    private val LOCAL_PLUGIN = Regex("""includeBuild\s*\(\s*"([^"]+)/gradle-plugin"\s*\)""")
    private val LOCAL_HOME = Regex("""goktHome\s*=\s*file\s*\(\s*"([^"]+)/cli/build/install/gokt"\s*\)""")

    /** How the build at [root] gets gokotlin, read from its files: a local checkout ([repo], `gokt init --local-rt`), else published artifacts of [version]. */
    private class Setup(val repo: String?, val version: String, val rtReplace: String, val pluginShared: Boolean, val repositories: Boolean, val mavenLocal: Boolean)

    private fun setupOf(root: Path): Setup {
        val settings = read(root.resolve("settings.gradle.kts"))
        val build = read(root.resolve("build.gradle.kts"))
        val goMod = read(root.resolve("go.mod"))
        // the checkout that the settings include the plugin from, or that the root project takes its compiler from (gokt init --local-rt writes both)
        val repo = listOfNotNull(LOCAL_PLUGIN.find(settings), LOCAL_HOME.find(build)).map { it.groupValues[1] }.firstOrNull { Files.isRegularFile(Path.of(it, "rt", "go.mod")) }
        val pinned = PLUGIN_VERSION.find(build)?.groupValues?.get(1)?.let { if (it.startsWith("v")) it else "v$it" }
        val version = rtRequire(goMod)?.takeIf { it != "v0.0.0" } ?: pinned ?: Init.goktVersion
        val catalog = read(root.resolve("gradle/libs.versions.toml"))
        val shared = repo != null || build.contains(BuildFiles.PLUGIN_ID) || (catalog.contains(BuildFiles.PLUGIN_ID) && build.contains("libs.plugins"))
        return Setup(repo, version, rtReplace(goMod), shared, !settings.contains("dependencyResolutionManagement"), build.contains("mavenLocal()") || settings.contains("mavenLocal()"))
    }

    private fun template(name: String, vars: Map<String, String>): String = Init.template(name, vars)

    /** Returns the exit code; messages go to [out], problems to [err]. */
    fun run(o: AddOptions, cwd: Path, out: PrintStream = System.out, err: PrintStream = System.err): Int {
        val root = gradleRoot(cwd, err) ?: return 1
        val settings = read(root.resolve("settings.gradle.kts"))
        // the project of the working directory must be one of this build (not a nested build of its own that an outer settings.gradle.kts does not know)
        val own = runCatching { ProjectLayout.findRoot(cwd) }.getOrNull()
        if (own != null && own != root && own.startsWith(root)) {
            val rel = root.relativize(own).toString().replace('\\', '/')
            if (!settings.contains("\"$rel\"") && !settings.contains("\":${rel.replace('/', ':')}\"")) {
                err.println("gokt: $own is not a project of the Gradle build in $root (its settings.gradle.kts does not include \"$rel\"): run gokt add in the build that $rel belongs to")
                return 1
            }
        }
        return if (o.kind == "dep") dependency(o, root, out, err) else project(o, root, settings, out, err)
    }

    private fun project(o: AddOptions, root: Path, settings: String, out: PrintStream, err: PrintStream): Int {
        val name = o.names[0]
        val app = o.kind == "app"
        nameProblem(name, !app)?.let { err.println("gokt: $it"); return 2 }
        val dir = root.resolve(name)
        val moveDir = o.moveRoot
        if (moveDir != null) {
            nameProblem(moveDir, false)?.let { err.println("gokt: --move-root: $it"); return 2 }
            if (moveDir == name) { err.println("gokt: --move-root $moveDir: the root project and the new project need different directories"); return 2 }
        }
        if (Files.exists(dir)) {
            err.println("gokt: $name exists in $root: pick another name (gokt add dep <project> <lib> adds a dependency to an existing project)")
            return 1
        }
        // P-174: the move of the root project, computed before anything is written
        var plan: MoveRoot.Plan? = null
        if (moveDir != null) {
            if ("." in o.uses) { err.println("gokt: --uses .: with --move-root the root project is $moveDir/, name it: --uses $moveDir"); return 1 }
            val (p, problem) = MoveRoot.plan(root, moveDir, moduleOf(read(root.resolve("go.mod"))) ?: "")
            if (problem != null) { err.println("gokt: $problem"); err.println("gokt: nothing was written"); return 1 }
            plan = p
        }
        // the root project as a library is named by its new directory after the move
        for (lib in o.uses) libraryProblem(root, if (lib == moveDir) "." else lib)?.let { err.println("gokt: --uses $lib: $it"); return 1 }
        val module = o.module ?: (modulePrefix(root) + "/" + name)
        if (module.isBlank() || module.any { it.isWhitespace() || it == '"' }) { err.println("gokt: '$module' is not a Go module path"); return 2 }
        val setup = setupOf(root)

        // the edits of the files of the build, all checked before anything is written
        val movedInclude = if (moveDir != null) BuildFiles.settingsInclude(settings, moveDir) else null
        val settingsEdit = BuildFiles.settingsInclude(movedInclude?.text ?: settings, name)
        val workFile = root.resolve("go.work")
        val rootModule = moveDir == null && Files.isRegularFile(root.resolve("go.mod"))
        val uses = (if (rootModule) listOf(".") else emptyList()) + (if (moveDir != null) listOf("./$moveDir") else emptyList()) + "./$name"
        val workExists = Files.isRegularFile(workFile)
        val workBefore = if (workExists) read(workFile).let { if (moveDir != null) MoveRoot.goWorkMoved(it, moveDir) else it } else ""
        val workEdit = if (workExists) BuildFiles.goWorkUse(workBefore, uses) else TextEdit(BuildFiles.newGoWork(template("go.work.tmpl", emptyMap()), GO_WORK_BASELINE, uses), true)
        val workMoved = workExists && workBefore != read(workFile)
        val workAdded = if (workExists) BuildFiles.goWorkUses(workBefore).let { have -> uses.filter { BuildFiles.normalizeDir(it) !in have } } else uses
        val problems = listOfNotNull(movedInclude?.problem, settingsEdit.problem, workEdit.problem)
        if (problems.isNotEmpty()) {
            for (p in problems) err.println("gokt: $p")
            err.println("gokt: nothing was written")
            return 1
        }

        val files = LinkedHashMap<String, String>() // path below root -> content, written in this order
        val vars = mutableMapOf("NAME" to name, "MODULE" to module, "PACKAGE" to goIdent(name), "RUN" to "$name ", "TASK" to ":$name:")
        if (setup.repo != null) {
            vars["REPO"] = setup.repo
            vars["RT_VERSION"] = "v0.0.0"
            vars["RT_REPLACE"] = "\nreplace $RT => ${setup.repo}/rt"
            files["$name/build.gradle.kts"] = template("build.gradle.kts.local.tmpl", vars)
        } else {
            vars["RT_VERSION"] = setup.version
            vars["RT_REPLACE"] = setup.rtReplace
            val repositories = if (setup.repositories) template("repositories.gradle.kts.tmpl", mapOf("MAVEN_LOCAL" to if (setup.mavenLocal) "    mavenLocal()\n" else "")) else ""
            files["$name/build.gradle.kts"] = template("build.gradle.kts.project.tmpl", mapOf("PLUGIN_VERSION" to if (setup.pluginShared) "" else " version \"${setup.version}\"", "REPOSITORIES" to repositories))
        }
        files["$name/go.mod"] = template("go.mod.tmpl", vars).replace("\n\n\n", "\n\n").trimEnd() + "\n"
        var yaml = template("gokt.yaml.tmpl", vars)
        if (app) yaml = yaml.replace("# program: genki\n", "program: ${goIdent(name)}\n")
        for (lib in o.uses) yaml = BuildFiles.yamlDependency(yaml, dependencyPath(name, lib)).text
        files["$name/gokt.yaml"] = yaml
        if (app) {
            files["$name/src/main/kotlin/Main.kt"] = template("Main.kt.tmpl", vars)
            files["$name/src/test/kotlin/MainTest.kt"] = template("MainTest.kt.tmpl", vars)
            for (run in listOf("goktRun", "goktDebug")) {
                val path = ".run/$name-$run.run.xml"
                if (!Files.exists(root.resolve(path))) files[path] = template("run-$run.xml.tmpl", vars)
            }
        } else {
            files["$name/src/main/kotlin/${goIdent(name)}/Library.kt"] = template("Library.kt.tmpl", vars)
            files["$name/src/test/kotlin/${goIdent(name)}/LibraryTest.kt"] = template("LibraryTest.kt.tmpl", vars)
        }
        // P-186: the go line of go.work is the newest go line of the modules it uses (the new project, the moved root project and every other one)
        var newest = GO_WORK_BASELINE
        for (d in BuildFiles.goWorkUses(workEdit.text)) {
            val goMod = if (d == name) files.getValue("$name/go.mod") else if (d == moveDir) read(root.resolve("go.mod")) else read(root.resolve(d).resolve("go.mod"))
            val v = BuildFiles.goDirective(goMod) ?: continue
            if (BuildFiles.compareGoVersions(v, newest) > 0) newest = v
        }
        val goEdit = BuildFiles.goWorkGo(workEdit.text, newest)
        val goBefore = BuildFiles.goDirective(workEdit.text)

        if (plan != null) MoveRoot.apply(root, plan)
        for ((path, text) in files) {
            val target = root.resolve(path)
            Files.createDirectories(target.parent)
            Files.writeString(target, text)
        }
        if (settingsEdit.changed || movedInclude?.changed == true) Files.writeString(root.resolve("settings.gradle.kts"), settingsEdit.text)
        if (workEdit.changed || workMoved || goEdit.changed) Files.writeString(workFile, goEdit.text)

        if (plan != null) {
            out.println("gokt: moved the root project into $moveDir/: ${plan.moves.joinToString(", ")}")
            out.println("gokt: rewritten for the move: ${plan.rewritten.joinToString(", ")}")
            out.println("gokt: the files were moved, not git mv'd: git add -A records the moves as renames")
        }

        val used = if (o.uses.isEmpty()) "" else ", uses " + o.uses.joinToString(", ") { if (it == ".") "the root project" else it }
        out.println("gokt: created the ${if (app) "app" else "library"} $name in ${root.resolve(name)}: module $module" + (if (app) ", program ${goIdent(name)}" else ", package ${goIdent(name)}") + used)
        val included = listOfNotNull(if (movedInclude?.changed == true) "include(\"$moveDir\")" else null, if (settingsEdit.changed) "include(\"$name\")" else null)
        out.println("gokt: settings.gradle.kts: " + if (included.isNotEmpty()) included.joinToString(", ") else "includes $name already")
        out.println("gokt: go.work: " + (if (workExists) "" else "created, ") + (if (workMoved) "use . is use ./$moveDir, " else "") + (if (workAdded.isEmpty()) "uses ./$name already" else workAdded.joinToString(", ") { "use $it" }) +
            if (workExists && goEdit.changed) ", go $newest (the newest go line of its modules; it was ${goBefore ?: "missing"})" else "")
        if (!setup.pluginShared) out.println("gokt: note: the root build.gradle.kts does not declare the gokotlin plugin, so $name/build.gradle.kts names its version; declare it once in the root instead: plugins { id(\"${BuildFiles.PLUGIN_ID}\") version \"${setup.version}\" apply false }")
        if (app) out.println("gokt: next: ./gradlew :$name:goktRun, or cd $name && gokt run")
        else out.println("gokt: next: gokt add app <name> --uses $name, or gokt add dep <app> $name")
        return 0
    }

    private fun dependency(o: AddOptions, root: Path, out: PrintStream, err: PrintStream): Int {
        val project = o.names[0]
        val libs = o.names.drop(1).distinct()
        if (project != ".") nameProblem(project, false)?.let { err.println("gokt: $it"); return 2 }
        val dir = projectDir(root, project)
        val label = if (project == ".") "the root project" else project
        if (!Files.isRegularFile(dir.resolve("go.mod"))) { err.println("gokt: $label is not a gokotlin project of this build: $dir has no go.mod"); return 1 }
        if (mainFile(dir) == null) {
            err.println("gokt: $label is a library (no fun main): path: dependencies are honoured only in the project that is built (ADR-0045), so list the library in the apps that use $label")
            return 1
        }
        val file = if (project == ".") "gokt.yaml" else "$project/gokt.yaml"
        var yaml = read(dir.resolve("gokt.yaml"))
        val added = ArrayList<String>()
        for (lib in libs) {
            if (lib == project) { err.println("gokt: $label cannot depend on itself"); return 1 }
            libraryProblem(root, lib)?.let { err.println("gokt: $lib: $it"); return 1 }
            val edit = BuildFiles.yamlDependency(yaml, dependencyPath(project, lib), file)
            edit.problem?.let { err.println("gokt: $it"); err.println("gokt: nothing was written"); return 1 }
            if (edit.changed) added.add(dependencyPath(project, lib))
            yaml = edit.text
        }
        if (added.isEmpty()) {
            out.println("gokt: $file lists ${libs.joinToString(", ")} already: nothing to change")
            return 0
        }
        Files.writeString(dir.resolve("gokt.yaml"), yaml)
        out.println("gokt: $file: dependencies: " + added.joinToString(", ") { "- path: $it" })
        return 0
    }
}
