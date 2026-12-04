import go.fmt.fprint
import go.os.getwd
import go.os.stderr
import go.strings.cut

/** The command line of the native `gokt` (ADR-0033): the table of cli/.../CommandTable.kt, the commands that need no JVM here, the rest handed to the JVM compiler. */
class Launcher(private val s: Settings) {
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
            val (name, _, _) = cut(a, "=")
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
                found[name] = cut(a, "=").second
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

    fun versionLine(): String = "gokt $GOKT_VERSION (Kotlin $KOTLIN_VERSION)"

    fun execute(argv: List<String>): Int {
        val first = argv.firstOrNull()
        if (first == null) {
            fprint(stderr, CommandTable.usage())
            return 2
        }
        if (first == "--help" || first == "-h" || first == "help") {
            print(CommandTable.usage())
            return 0
        }
        if (first == "--version") {
            println(versionLine())
            val root = findProjectRoot(cwd())
            val pinned = if (root != null) pinnedVersion(root) else null
            if (pinned != null && pinned != GOKT_VERSION) println("this project uses gokotlin $pinned (build.gradle.kts); its commands run that version")
            return 0
        }
        val command = CommandTable.find(first)
        if (command == null) {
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
        if (command.name == "clean") {
            val flags = parseFlags(command, rest) ?: return 2
            return clean(cwd(), flags.containsKey("--all"))
        }
        if (command.name == "doctor") {
            parseFlags(command, rest) ?: return 2
            return doctor(s, cwd())
        }
        if (command.name == "setup") {
            val flags = parseFlags(command, rest) ?: return 2
            return setup(s, flags["--version"]?.let { normalizeVersion(it) } ?: versionFor(cwd()))
        }
        return delegate(s, versionFor(cwd()), argv)
    }
}

/** `gokt setup`: fetch the JDK, the compiler jars and `gokt-bind` of [version] now, build nothing. */
fun setup(s: Settings, version: String): Int {
    val jdk = ensureJdk(s)
    println("gokt: JDK ${jdk.major} at ${jdk.home} (${jdk.source})")
    ensureCompiler(s, version)
    println("gokt: compiler $version ready" + if (s.jvmHome != null) " (GOKT_JVM_HOME)" else " in ${jarsDir(s, version)}")
    if (go.os.getenv("GOKT_BIND").isEmpty() && go.os.getenv("GOKT_BIND_DIR").isEmpty() && s.jvmHome == null) println("gokt: gokt-bind ${version} ready at ${ensureBind(s, version)}")
    return 0
}
