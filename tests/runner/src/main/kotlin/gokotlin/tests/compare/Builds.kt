package gokotlin.tests.compare

import gokotlin.tests.GoTool
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** What became of a program. All but [SAME] are worth a look; [REFUSED] is a message of the compiler, which `docs/dialect.md` may promise. */
enum class Kind(val text: String) {
    SAME("same output"),
    DIFFERENT("different output"),
    CRASH("the Go program ends early"),
    HANG("the Go program does not end"),
    INVALID_GO("Go that does not compile"),
    INTERNAL("internal error"),
    ENDLESS("the compiler does not end"),
    VET("finding of go vet"),
    REFUSED("refused with a message"),
    /** kotlinc refuses it, or the JVM program does not end: a fault of the generator. */
    INVALID("no valid Kotlin program"),
}

/** The result for one program and one build ([prod] or not). [detail] is a message, or the first lines that differ. */
class Outcome(val kind: Kind, val prod: Boolean, val detail: String, val jvm: String = "", val go: String = "")

/** Compiles many programs, each a package of its own, in one compile for the JVM and one for Go, and runs each side in one process. */
class Builds(private val work: Path, private val rt: Path) : AutoCloseable {
    private val translator = Translator(work)
    private var compiles = 0

    /** Where the time went, in milliseconds. */
    val times = java.util.TreeMap<String, Long>()

    private inline fun <T> timed(what: String, f: () -> T): T {
        val start = System.nanoTime()
        try { return f() } finally { times.merge(what, (System.nanoTime() - start) / 1_000_000, Long::plus) }
    }

    /** The outcome of each program for each value of [prod] in [builds], by its name. */
    fun compare(programs: List<Program>, builds: List<Boolean> = listOf(false, true)): Map<String, List<Outcome>> {
        val invalid = HashMap<String, String>()
        val jvm = jvm(programs, invalid)
        val valid = programs.filter { it.name !in invalid }
        val outcomes = HashMap<String, List<Outcome>>()
        // a program that does not run in the first build is not built again: what it says would be the same
        for (prod in builds) for ((name, o) in go(valid.filter { p -> outcomes[p.name].orEmpty().all { it.jvm.isNotEmpty() } }, prod, jvm)) outcomes.merge(name, listOf(o)) { a, b -> a + b }
        return programs.associate { p -> p.name to (invalid[p.name]?.let { listOf(Outcome(Kind.INVALID, false, it)) } ?: outcomes.getValue(p.name)) }
    }

    override fun close() = translator.close()

    // --- the JVM

    /** The output of each program on the JVM; [invalid] gets those that kotlinc refuses and those that do not end. */
    private fun jvm(programs: List<Program>, invalid: MutableMap<String, String>): Map<String, String> {
        val src = fresh("jvm-src")
        val classes = fresh("jvm-classes")
        for (p in programs) Files.writeString(src.resolve("${p.name}.kt"), p.text)
        val classPath = System.getProperty("java.class.path")
        val stdlib = classPath.split(java.io.File.pathSeparator).first { Regex("kotlin-stdlib-[\\d.]+(-\\w+)?\\.jar").matches(Path.of(it).fileName.toString()) }
        timed("kotlinc") {
            while (true) {
                val sources = programs.filter { it.name !in invalid }.map { src.resolve("${it.name}.kt").toString() }
                if (sources.isEmpty()) return emptyMap()
                val argFile = Files.write(work.resolve("kotlinc.args"), listOf("-no-stdlib", "-no-reflect", "-nowarn", "-cp", stdlib, "-d", classes.toString()) + sources)
                val r = GoTool.exec(work, Translator.java(), "-Xmx3g", "-Xss16m", "-cp", classPath, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "@$argFile", timeoutSeconds = 900)
                if (r.exit == 0) break
                val refused = messages(r.stderr.lines(), src).filter { it.key !in invalid }
                check(refused.isNotEmpty()) { "kotlinc failed:\n${(r.stdout + r.stderr).take(4000)}" }
                invalid += refused
            }
        }
        val runnable = programs.filter { it.name !in invalid }.map { it.name }
        val runs = timed("run jvm") { run(runnable) { from -> listOf(Translator.java(), "-Xmx1g", "-cp", "$classPath${java.io.File.pathSeparator}$classes", "gokotlin.tests.compare.JvmHost") + runnable.drop(from) } }
        for ((name, r) in runs) if (r.end != null) invalid[name] = "on the JVM: ${r.end}"
        return runs.mapValues { it.value.output }
    }

    // --- Go

    private fun go(programs: List<Program>, prod: Boolean, jvm: Map<String, String>): Map<String, Outcome> {
        val label = if (prod) "prod" else "dev"
        val outcomes = HashMap<String, Outcome>()
        compiles = 0
        val src = fresh("go-src-$label")
        val out = fresh("go-$label")
        for (p in programs) Files.writeString(src.resolve("${p.name}.kt"), p.text)
        timed("gokotlin $label") { translate(programs.map { it.name }, src, out, prod, outcomes) }
        Files.writeString(out.resolve("go.mod"), "module ${Translator.MODULE}\n\ngo 1.26\n\nrequire $RT v0.0.0\n\nreplace $RT => ${rt.toAbsolutePath().normalize()}\n")
        val binary = out.resolve("programs")
        timed("go build $label") {
            while (true) {
                writeMain(out, programs.map { it.name }.filter { it !in outcomes })
                val r = GoTool.exec(out, "go", "build", "-gcflags=-e", "-o", binary.toString(), ".", timeoutSeconds = 1800)
                if (r.exit == 0) break
                val bad = byPackage(r.stderr).filter { it.key !in outcomes }
                check(bad.isNotEmpty()) { "go build failed:\n${(r.stdout + r.stderr).take(4000)}" }
                for ((name, text) in bad) outcomes[name] = Outcome(Kind.INVALID_GO, prod, text)
            }
        }
        val runnable = programs.map { it.name }.filter { it !in outcomes }
        println("  $label: ${programs.size} programs, $compiles compiles")
        for ((name, r) in timed("run go $label") { run(runnable) { from -> listOf(binary.toString(), "$from") } }) {
            val want = jvm.getValue(name)
            outcomes[name] = when {
                r.end == HUNG -> Outcome(Kind.HANG, prod, difference(want, r.output), want, r.output)
                r.end != null -> Outcome(Kind.CRASH, prod, r.end, want, r.output)
                r.output != want -> Outcome(Kind.DIFFERENT, prod, difference(want, r.output), want, r.output)
                else -> Outcome(Kind.SAME, prod, "", want, want)
            }
        }
        if (!prod) timed("go vet") {
            val r = GoTool.exec(out, "go", "vet", "./...", timeoutSeconds = 1800)
            for ((name, text) in byPackage(r.stderr)) outcomes[name]?.takeIf { it.kind == Kind.SAME }?.let { outcomes[name] = Outcome(Kind.VET, prod, text, it.jvm, it.go) }
        }
        return outcomes
    }

    /** Compiles the programs [names] to Go. One that is refused gets its outcome, and the others are compiled again without it. */
    private fun translate(names: List<String>, src: Path, out: Path, prod: Boolean, outcomes: MutableMap<String, Outcome>) {
        fun compile(some: List<String>) = translator.compile(some, src, out, prod, seconds = 30L + some.size).also { compiles++ }
        fun stops(r: Translator.Result?) = r == null || r.exit == 2
        fun stopped(r: Translator.Result?) = if (r == null) Outcome(Kind.ENDLESS, prod, "the compiler does not end") else Outcome(Kind.INTERNAL, prod, r.internal)
        while (true) {
            val left = names.filter { it !in outcomes }
            if (left.isEmpty()) return
            val r = compile(left)
            when {
                r?.exit == 0 -> return
                stops(r) -> {
                    val named = Regex("\\b(s\\d+p\\d+)\\b").find(r?.internal.orEmpty())?.value
                    val culprits = if (named in left) listOf(named!!) else left.chunked(16).filter { stops(compile(it)) }.flatten().filter { stops(compile(listOf(it))) }
                    for (n in culprits.ifEmpty { left }) outcomes[n] = stopped(if (named == null) compile(listOf(n)).takeIf { stops(it) } ?: r else r)
                }
                else -> {
                    val refused = messages(r!!.diagnostics.flatMap { it.lines() }, src)
                    check(refused.isNotEmpty()) { "the compiler refuses the programs without naming one:\n" + r.diagnostics.take(20).joinToString("\n") }
                    for ((name, text) in refused) outcomes[name] = Outcome(Kind.REFUSED, prod, text)
                }
            }
        }
    }

    private fun writeMain(out: Path, names: List<String>) {
        val text = StringBuilder("package main\n\nimport (\n\t\"fmt\"\n\t\"os\"\n\t\"strconv\"\n\n")
        for (n in names) text.append("\t\"${Translator.MODULE}/$n\"\n")
        text.append(")\n\nfunc main() {\n\tprograms := []func(){\n")
        for (n in names) text.append("\t\t$n.Program,\n")
        text.append("\t}\n\tnames := []string{\n")
        for (n in names) text.append("\t\t\"$n\",\n")
        text.append("\t}\n\tfrom, _ := strconv.Atoi(os.Args[1])\n\tfor i := from; i < len(programs); i++ {\n\t\tfmt.Println(\"$MARK\" + names[i])\n\t\tprograms[i]()\n\t}\n}\n")
        Files.writeString(out.resolve("main.go"), text)
    }

    // --- both

    private fun fresh(name: String): Path = work.resolve(name).also { it.toFile().deleteRecursively(); Files.createDirectories(it) }

    /** The error messages of a compiler by program: `s1p0007.kt:3:5: error: text`. */
    private fun messages(lines: List<String>, src: Path): Map<String, String> {
        val found = LinkedHashMap<String, String>()
        for (line in lines) {
            val m = Regex("^(?:.*/)?(s\\d+p\\d+)\\.kt:(\\d+):(\\d+): error: (.*)$").find(line) ?: continue
            found.merge(m.groupValues[1], "${m.groupValues[2]}: ${m.groupValues[4]}") { a, b -> "$a\n$b" }
        }
        return found
    }

    /** The messages of `go build` and `go vet` by package: a line `# module/package` stands before those of a package. */
    private fun byPackage(text: String): Map<String, String> {
        val found = LinkedHashMap<String, String>()
        var name: String? = null
        for (line in text.lines()) {
            if (line.startsWith("# ")) { name = line.removePrefix("# ").removePrefix("[").removePrefix("${Translator.MODULE}/").removeSuffix("]").takeIf { it.startsWith("s") }; continue }
            if (name != null && line.isNotBlank()) found.merge(name, line.trim()) { a, b -> "$a\n$b" }
        }
        return found
    }

    /** The output of one program; [end] says why it did not come to its end. */
    private class Run(val output: String, val end: String?)

    /**
     * Runs the programs [names] in one process, which prints [MARK] and the name before each. When a program ends the process, or prints nothing new for [SILENCE] seconds, the process
     * is started again with the next one: [command] gets the number of the first program to run.
     */
    private fun run(names: List<String>, command: (Int) -> List<String>): Map<String, Run> {
        val runs = LinkedHashMap<String, Run>()
        while (runs.size < names.size) {
            val from = runs.size
            val p = ProcessBuilder(command(from)).directory(work.toFile()).also { it.environment()["GOMEMLIMIT"] = "2GiB"; it.environment()["GOTRACEBACK"] = "single" }.start()
            p.outputStream.close()
            var err = ""
            val errors = thread(isDaemon = true) { err = p.errorStream.bufferedReader().readText() }
            var last = System.nanoTime()
            var hung = false
            val watchdog = thread(isDaemon = true) {
                while (p.isAlive) {
                    if (System.nanoTime() - last > SILENCE * 1_000_000_000L) { hung = true; p.destroyForcibly() }
                    Thread.sleep(200)
                }
            }
            var output = StringBuilder()
            var name: String? = null
            for (line in p.inputStream.bufferedReader().lineSequence()) {
                if (line.startsWith(MARK)) {
                    last = System.nanoTime()
                    name?.let { runs[it] = Run(output.toString(), null) }
                    name = line.removePrefix(MARK)
                    output = StringBuilder()
                } else if (output.length < MAX_OUTPUT) output.append(line).append('\n')
            }
            p.waitFor(10, TimeUnit.SECONDS)
            errors.join()
            watchdog.join()
            check(name != null || p.exitValue() == 0) { "nothing ran: $err" }
            if (name != null) runs[name] = Run(output.toString(), if (hung) HUNG else if (p.exitValue() == 0) null else "exit ${p.exitValue()}: " + err.lines().take(12).joinToString("\n"))
        }
        return runs
    }

    companion object {
        private const val RT = "github.com/CaspianVahagn/gokotlin/rt"
        internal const val MARK = "\u0001"
        private const val SILENCE = 15
        private const val MAX_OUTPUT = 400_000
        private const val HUNG = "does not end"

        /** The message of [o] without what changes with the program around it (positions, numbers, the name of an unused variable); for an output the lines that differ. */
        fun normal(o: Outcome): String = when (o.kind) {
            Kind.REFUSED, Kind.INTERNAL, Kind.INVALID_GO, Kind.VET, Kind.CRASH -> o.detail.lines().first().replace(Regex("^\\S*?:\\d+:(\\d+:)?|(declared and not used:).*|\\S+ (?=declared and not used)")) { it.groupValues[2] }.replace(Regex("\\d+"), "#").trim()
            else -> o.detail
        }

        /** What `known.txt` compares: all that differs, so that a second difference in a program that is known is seen. */
        fun signature(o: Outcome): String = digest(
            if (o.kind == Kind.DIFFERENT) o.jvm.lines().zip(o.go.lines()).filter { (a, b) -> a != b }.joinToString("\n") + o.go.lines().size
            else o.detail.replace(Regex("(?m)^\\S*?(\\d+:)+(\\d+:?)?|0x[0-9a-f]+|goroutine \\d+"), "")
        )

        /** The first lines that differ, as `jvm: ..` and `go: ..`. */
        fun difference(jvm: String, go: String): String {
            val a = jvm.lines()
            val b = go.lines()
            val i = (0 until maxOf(a.size, b.size)).firstOrNull { a.getOrNull(it) != b.getOrNull(it) } ?: return ""
            return "jvm: ${a.getOrNull(i) ?: "<end>"}\ngo:  ${b.getOrNull(i) ?: "<end>"}"
        }
    }
}

/** Runs the compiled programs [main]'s arguments name, in this process. */
object JvmHost {
    @JvmStatic
    fun main(names: Array<String>) {
        val out = java.io.PrintStream(java.io.FileOutputStream(java.io.FileDescriptor.out), true)
        for (n in names) {
            out.println(Builds.MARK + n)
            Class.forName("$n.${n.replaceFirstChar { it.uppercase() }}Kt").getMethod("program").invoke(null)
            System.out.flush()
        }
    }
}
