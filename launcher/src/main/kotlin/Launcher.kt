import gokotlin.tui.Role
import gokotlin.tui.Tui
import gokotlin.tui.UiKind
import go.fmt.fprint
import go.os.chdir
import go.os.getwd
import go.os.stderr
import go.path.filepath.join

/** The command line of the native `gokt` (ADR-0033): the table of cli/.../CommandTable.kt, the commands that need no JVM here, the rest handed to the JVM compiler. */
class Launcher(private val s: Settings, private val tui: Tui) {
    private fun cwd(): String = getwd()

    private fun usageError(c: Command, message: String): Int {
        note(message)
        eprintln("usage: gokt ${c.name} ${c.synopsis}  (gokt ${c.name} --help)")
        return 2
    }

    /** The options of a native command, checked against the table like the JVM CLI does: `--flag`, `--flag value` and `--flag=value`. Null with a message printed for a bad line. */
    private fun parseFlags(c: Command, args: List<String>): Map<String, String>? {
        val found = mutableMapOf<String, String>()
        var i = 0
        while (i < args.size) {
            val a = args[i++]
            if (a == "--") {
                usageError(c, "gokt ${c.name} takes no program arguments after --")
                return null
            }
            if (!a.startsWith("--")) {
                usageError(c, "unexpected argument '$a' for gokt ${c.name}")
                return null
            }
            val name = a.substringBefore("=")
            val flag = c.flags.firstOrNull { it.name == name }
            if (flag == null) {
                usageError(c, "unknown option '$a' for gokt ${c.name}")
                return null
            }
            if (flag.value == null) {
                if (a.contains("=")) {
                    usageError(c, "${flag.name} takes no value")
                    return null
                }
                found[name] = ""
            } else if (a.contains("=")) {
                found[name] = a.substringAfter("=")
            } else {
                val v = args.getOrNull(i)
                if (v == null || v.startsWith("--")) {
                    usageError(c, "${flag.name} needs a value ${flag.value}")
                    return null
                }
                i++
                found[name] = v
            }
        }
        return found
    }

    fun versionLine(): String = "gokt $GOKT_GO_VERSION (Kotlin $KOTLIN_VERSION)"

    /** The wrapper of the build that the project at [root] belongs to (the root of a workspace, P-169); Gradle started in [root] runs the tasks of that project. */
    private fun gradlew(root: String): String = join(gradleRootFor(root), if (go.runtime.GOOS == "windows") "gradlew.bat" else "gradlew")

    private fun hasGradlew(root: String): Boolean = isFile(join(gradleRootFor(root), "gradlew"))

    /** The JDK 25 that gokt found (never downloads), for `JAVA_HOME` of `./gradlew`; null when there is none or it cannot be told. */
    private fun javaHome(root: String): String? = try {
        resolveJdk(s, JdkEnv.process(root)).choice?.home
    } catch (e: GoktException) {
        null
    }

    /** The Gradle tasks of the project at [root]: the cache while the build files are unchanged and not [refresh], else Gradle's answer behind a spinner. */
    private fun loadTasks(root: String, refresh: Boolean): TaskList {
        if (!refresh) {
            val cached = cachedTasks(root)
            if (cached != null) return cached
        }
        if (!hasGradlew(root)) return TaskList(emptyList(), "no Gradle wrapper")
        val env = gradleEnvironment(javaHome(root))
        val gradle = { args: List<String> -> captureIn(root, env, gradlew(root), args) }
        return tui.withSpinnerResult("Reading the Gradle tasks", "gokt: reading the Gradle tasks (./gradlew goktTasks)") { fetchTasks(root, gradlePathOf(root), gradle) }
    }

    /** `gokt tasks`: the commands and the Gradle tasks as lines on stdout, or one JSON line with `--json`. At the root of a workspace the tasks of every project, by path (P-172). */
    private fun tasksCommand(flags: Map<String, String>): Int {
        val root = findGradleDir(cwd())
        val list = if (root == null) TaskList(emptyList(), "no project") else loadTasks(root, flags.containsKey("--refresh"))
        val entries = entriesOf(CommandTable.commands, list.tasks)
        if (flags.containsKey("--json")) println(tasksJson(entries)) else print(tasksText(entries, list.source))
        if (root != null && list.tasks.isEmpty()) eprintln("gokt: no Gradle tasks (${list.source})")
        return 0
    }

    /** `gokt help <name>`: the help of a command (as `gokt <name> --help`), else the text of a Gradle task of the project. */
    private fun helpTopic(name: String): Int {
        val command = CommandTable.find(name)
        if (command != null) {
            print(CommandTable.help(command))
            return 0
        }
        val root = findGradleDir(cwd())
        if (root != null) {
            val task = loadTasks(root, false).tasks.firstOrNull { it.name == name }
            if (task != null) {
                print(taskHelp(task))
                if (hasGradlew(root)) {
                    val detail = captureIn(root, gradleEnvironment(javaHome(root)), gradlew(root), listOf("-q", "--console=plain", "help", "--task", name))
                    if (detail != null && detail.trim().isNotEmpty()) print("\ngradle help --task $name:\n" + detail)
                }
                return 0
            }
        }
        note("no command or task named '$name': gokt tasks lists them")
        return 2
    }

    /** Runs a palette entry: a Gradle task through the wrapper (its output streamed as it is), a command of this front end as if it was typed, with arguments asked for where it needs them. */
    private fun runEntry(root: String, e: Entry): Int {
        if (e.gradle) {
            note("./gradlew ${e.name}")
            return runInherited(gradlew(root), listOf(e.name), gradleEnvironment(javaHome(root)), root)
        }
        val c = CommandTable.find(e.name) ?: return 2
        var args: List<String> = emptyList()
        if (asksForArguments(c)) args = tui.input("Arguments for gokt ${c.name} ${c.synopsis}").trim().split(" ").filter { it.isNotEmpty() }
        return execute(listOf(c.name) + args)
    }

    /** `gokt` without arguments on a terminal in a project: the palette of the commands and the Gradle tasks. */
    private fun palette(root: String): Int {
        val list = loadTasks(root, false)
        val entry = pickEntry(tui, entriesOf(CommandTable.commands, list.tasks)) ?: return 2
        return runEntry(root, entry)
    }

    /**
     * `gokt sync`: `./gradlew goktSync` where there is a wrapper and the plugin; else the compiler's `bind` and `build`, which write the same files. At the root of a workspace
     * (P-172) the same for every project: `./gradlew goktSync` there runs the task of each one.
     */
    private fun syncCommand(): Int {
        val workspace = findWorkspaceRoot(cwd())
        if (workspace != null) return syncWorkspace(workspace)
        val root = findProjectRoot(cwd()) ?: throw GoktException(projectWithoutGoMod(cwd()) ?: "gokt sync: no go.mod here or above")
        if (hasGradlew(root) && pinnedVersion(root) != null) {
            note("./gradlew goktSync")
            return runInherited(gradlew(root), listOf("goktSync"), gradleEnvironment(javaHome(root)), root)
        }
        // P-252c: bind and build as the commands of this gokt (natively, or the command line of a toolchain that predates compile requests)
        val bound = execute(listOf("bind"))
        if (bound != 0) return bound
        return execute(listOf("build"))
    }

    /** `gokt sync` at the root of the workspace [ws] (P-172): `./gradlew goktSync` of all projects, else `bind` and `build` of the compiler in each project, in the order of their paths. */
    private fun syncWorkspace(ws: String): Int {
        val projects = includedProjects(ws)
        if (projects.isEmpty()) throw GoktException("gokt sync: the workspace $ws has no gokotlin project yet (gokt add app|lib <name> adds one)")
        if (hasGradlew(ws) && declaresPlugin(ws)) {
            note("./gradlew goktSync (${projects.joinToString(", ")})")
            return runInherited(gradlew(ws), listOf("goktSync"), gradleEnvironment(javaHome(ws)), ws)
        }
        val back = cwd()
        try {
            for (p in projects) {
                note("$p: gokt bind, gokt build")
                chdir(join(ws, p))
                val bound = execute(listOf("bind"))
                if (bound != 0) return bound
                val built = execute(listOf("build"))
                if (built != 0) return built
            }
        } finally {
            chdir(back)
        }
        return 0
    }

    /** Before `build` / `run` on a terminal: the problems of the project readiness, a few lines on stderr (plain mode says nothing: its output stays the JVM compiler's). */
    private fun readinessNote() {
        val root = findProjectRoot(cwd()) ?: return
        val go = if (go.os.exec.lookPathResult("go").isSuccess) capture("go", listOf("env", "GOVERSION")) else null
        val lines = readinessSummary(checkProject(root, ReadinessEnv(go, null, GOKT_VERSION)))
        for (line in lines) eprintln(tui.paint(Role.WARNING, "gokt: $line"))
    }

    fun execute(argv: List<String>): Int {
        val first = argv.firstOrNull()
        if (first == null) {
            // the palette only where someone looks at it: a terminal (or accessible) interface, no --yes, inside a project or at the root of a workspace (ADR-0040 section 2, P-172)
            val root = findGradleDir(cwd())
            if (root != null && tui.ui.kind != UiKind.PLAIN && !tui.ui.yes) return palette(root)
            fprint(stderr, CommandTable.usage())
            return 2
        }
        if (first == "help" && argv.size > 1) return helpTopic(argv[1])
        if (first == "--help" || first == "-h" || first == "help") {
            print(CommandTable.usage())
            return 0
        }
        if (first == "--version") {
            println(versionLine())
            val root = findGradleDir(cwd())
            val pinned = if (root != null) pinnedVersion(root) else null
            if (pinned != null && pinned != GOKT_VERSION) println("this project uses gokotlin $pinned (build.gradle.kts); its commands run that version")
            return 0
        }
        // hidden: the manual check of the interface (docs/dev-setup.md), not in the command table, so the usage is unchanged
        if (first == "tui-demo") return tuiDemo(tui)
        // hidden: the digest of a build as this front end computes it (P-251, NativeDigestTest compares it with the JVM's)
        if (first == "build-digest") return buildDigestCommand(s, versionFor(cwd()), argv.drop(1))
        // hidden: the compile request a build here would send, without go.mod changes or a JVM (P-252a, NativeRequestTest compares it with the JVM's own resolution)
        if (first == "build-request") return buildRequestCommand(argv.drop(1))
        // hidden: the names a source uses (P-253, NativeSourceScanTest compares them with the JVM's parse), the stubs of a set of sources (the golden runner and the driver
        // tests, P-260) and the stub generator alone (StubGeneratorTest, P-260); BindCommands.kt
        if (first == "source-names") return sourceNamesCommand(argv.drop(1))
        if (first == "bind-stubs") return bindStubsCommand(argv.drop(1))
        if (first == "stub-gen") return stubGenCommand(argv.drop(1))
        val command = CommandTable.find(first)
        if (command == null) {
            // a Gradle task of the project that the cache knows (gokt goktSync; gokt :app-a:goktRun at the root of a workspace): run through the wrapper
            val root = findGradleDir(cwd())
            val known = if (root == null) null else cachedTasks(root)
            if (root != null && known != null && known.tasks.any { first == it.name }) {
                return runInherited(gradlew(root), argv, gradleEnvironment(javaHome(root)), root)
            }
            note("unknown command '$first'")
            fprint(stderr, CommandTable.usage())
            return 2
        }
        val rest = argv.drop(1)
        val beforeDashes = rest.takeWhile { it != "--" }
        if ("--help" in beforeDashes || "-h" in beforeDashes) {
            print(CommandTable.help(command))
            return 0
        }
        if (command.name == "init") {
            val opts = parseInit(rest)
            if (opts == null) {
                eprintln("usage: gokt ${command.name} ${command.synopsis}  (gokt init --help)")
                return 2
            }
            return runInit(opts)
        }
        if (command.name == "add") {
            val opts = parseAdd(rest)
            if (opts == null) {
                eprintln("usage: gokt add $ADD_USAGE  (gokt add --help)")
                return 2
            }
            return runAdd(opts, cwd())
        }
        if (command.name == "clean") {
            val flags = parseFlags(command, rest) ?: return 2
            return clean(cwd(), flags.containsKey("--all"))
        }
        if (command.name == "doctor") {
            val flags = parseFlags(command, rest) ?: return 2
            return doctor(s, cwd(), JdkEnv.process(cwd()), tui, flags.containsKey("--fix"))
        }
        if (command.name == "tasks") {
            val flags = parseFlags(command, rest) ?: return 2
            return tasksCommand(flags)
        }
        if (command.name == "sync") {
            parseFlags(command, rest) ?: return 2
            return syncCommand()
        }
        if (command.name == "jdk") {
            val flags = parseFlags(command, rest) ?: return 2
            return jdkCommand(s, tui, JdkEnv.process(cwd()), flags)
        }
        if (command.name == "setup") {
            val flags = parseFlags(command, rest) ?: return 2
            return setup(s, flags["--version"]?.let { mavenVersionOf(it) } ?: versionFor(cwd()), tui)
        }
        // P-252c: a JVM front end (gokt-jvm, the Gradle plugin, the tests) started this gokt and compiles the requests itself, with its own toolchain
        val server = s.compileServer
        if (command.name == "serve") {
            val flags = parseFlags(command, rest) ?: return 2
            if (flags.containsKey("--stop") && flags.containsKey("--status")) return usageError(command, "--stop and --status do not go together")
            // P-254: the daemon of the front end's toolchain, else of the project's version (its jars fetched when they are not cached)
            if (server != null) return serveCommand(s, flags, server.version, { server.classpath }, tui)
            val version = versionFor(cwd())
            return serveCommand(s, flags, version, { cachedClasspath(s, version) ?: ensureCompiler(s, version) }, tui)
        }
        if (server != null && (command.name in REQUEST_COMMANDS || command.name == "bind")) {
            val format = toolchainRequestFormat(server.classpath)
            if (format != REQUEST_FORMAT) throw GoktException(frontEndFormatMismatch(server.version, format), 2)
            if (command.name == "bind") return nativeBind(s, server.version, server.classpath, command, rest)
            return requestCommand(s, server.version, server.classpath, command, rest, tui)
        }
        if (tui.ui.kind != UiKind.PLAIN && !tui.ui.yes && (command.name == "build" || command.name == "run" || command.name == "test" || command.name == "debug")) readinessNote()
        if (command.name == "bind") {
            // P-252c: the stubs are written here when the toolchain reads compile requests and is of this gokt's version; another toolchain binds itself (its command line)
            val version = versionFor(cwd())
            val classpath = cachedClasspath(s, version) ?: ensureCompiler(s, version)
            if (version == GOKT_VERSION && toolchainRequestFormat(classpath) == REQUEST_FORMAT) return nativeBind(s, version, classpath, command, rest)
            return delegate(s, version, argv, tui)
        }
        if (command.name in REQUEST_COMMANDS) {
            val version = versionFor(cwd())
            // P-252a: a toolchain that reads compile requests gets one: the project is resolved here, the JVM only compiles (NativeBuild.kt). The jars are fetched first when
            // they are not cached; a build with nothing to do then still needs no JVM. P-252b: debug, export and api-* too (NativeDebug.kt, NativeExport.kt, NativeApi.kt)
            val cached = cachedClasspath(s, version)
            val classpath = if (cached != null) cached else {
                ensureJdk(s, tui)
                ensureCompiler(s, version)
            }
            val format = toolchainRequestFormat(classpath)
            if (format != null && format != REQUEST_FORMAT) throw GoktException(requestFormatMismatch(version, format), 2)
            if (format != null) return requestCommand(s, version, classpath, command, rest, tui)
            // a toolchain from before P-252a: its own command line (ADR-0033, P-252 decision 3); P-251: a build with no changed input ends here, without a JVM
            if (command.name == "build") {
                val skipped = noopBuild(s, version, rest)
                if (skipped != null) return skipped
            }
            return delegate(s, version, argv, tui)
        }
        return delegate(s, versionFor(cwd()), argv, tui)
    }
}

/** `gokt bind` here (P-252c): the options of the table, a usage problem as for the other commands ([bindCommand]). */
fun nativeBind(s: Settings, version: String, classpath: String, c: Command, args: List<String>): Int {
    try {
        val p = parseCommandLine(c, args)
        val cwd = try {
            physicalCwd()
        } catch (e: NoNativeDecision) {
            throw GoktException(e.message ?: "the working directory cannot be resolved")
        }
        // P-761: a build beside this one reads the stubs that are written here
        val root = try { findBuildRoot(cwd) } catch (e: GoktException) { null }
        val lock = if (root == null || "--out" in p.flags) null else lockProject(root) // `--out` writes nothing into the project
        try {
            return bindCommand(s, version, classpath, p, cwd)
        } finally {
            lock?.release()
        }
    } catch (e: UsageProblem) {
        note(e.message ?: "usage")
        eprintln("usage: gokt ${c.name} ${c.synopsis}  (gokt ${c.name} --help)")
        return 2
    }
}

/** The line for a front end whose toolchain reads request format [format] (null: none) instead of this gokt's. */
fun frontEndFormatMismatch(version: String, format: Int?): String =
    "the compiler of the front end (gokotlin ${goVersionOf(version)}) reads compile requests of format ${format ?: "none"}, this gokt ($GOKT_GO_VERSION) writes format $REQUEST_FORMAT: " +
        "run the native gokt of version ${goVersionOf(version)} (go install github.com/CaspianVahagn/gokotlin/gokt@${goVersionOf(version)})"

/** The commands that a toolchain reading compile requests gets as a request (P-252a: build, run, test; P-252b: debug, export, api-dump, api-check). */
val REQUEST_COMMANDS = setOf("build", "run", "test", "debug", "export", "api-dump", "api-check")

/** `gokt setup`: fetch the JDK, the compiler jars and `gokt-bind` of [version] now, build nothing. */
fun setup(s: Settings, version: String, tui: Tui? = null): Int {
    var jdk = ensureJdk(s, tui)
    // P-132 (Q353): the JDK that gokt downloaded earlier is replaced by the current Temurin (the checksum is verified as for every download); a JDK found elsewhere is the user's
    if (jdk.home == jdkHomeIn(downloadedJdk(s)) && !s.noDownload) {
        val newer = newerJdkUrl(s)
        if (newer != null) {
            note("a newer Temurin $REQUIRED_JAVA is available (${jdkArchiveName(newer)}): refreshing the downloaded JDK")
            jdk = downloadJdk(s)
        }
    }
    println("gokt: JDK ${jdk.major} at ${jdk.home} (${jdk.source})")
    val classpath = ensureCompiler(s, version)
    println("gokt: compiler $version ready" + if (s.jvmHome != null) " (GOKT_JVM_HOME)" else " in ${jarsDir(s, version)}")
    if (go.os.getenv("GOKT_BIND").isEmpty() && go.os.getenv("GOKT_BIND_DIR").isEmpty() && s.jvmHome == null) println("gokt: gokt-bind ${version} ready at ${ensureBind(s, version)}")
    // P-250: the start-up cache now, so that the first build starts from it
    prepareAot(s, join(jdk.home, "bin", javaExecutable()), classpath, listOf("JAVA_HOME=${jdk.home}") + bindEnvironment(s, version))
    return 0
}
