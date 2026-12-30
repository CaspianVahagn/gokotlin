package gokotlin.tests.compare

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.system.exitProcess

/** An outcome that is not "same output", as a line of `known.txt`: the program, the build, the kind and a signature that changes when the difference does. */
class Finding(val program: String, val outcome: Outcome) {
    val build = if (outcome.prod) "prod" else "dev"
    val signature = Builds.signature(outcome)
}

/** A line of `known.txt`: a [Finding] of an earlier run with the name of its [cause]; the signature `*` stands for any (an output that differs from run to run). */
class Known(val program: String, val build: String, val kind: String, val signature: String, val cause: String) {
    fun covers(f: Finding) = program == f.program && build == f.build && kind == f.outcome.kind.name && (signature == "*" || signature == f.signature)

    companion object {
        /** The words of a text file by line, without empty lines and `#` comments. */
        fun words(file: Path, count: Int): List<List<String>> =
            if (!Files.isRegularFile(file)) emptyList()
            else Files.readAllLines(file).filter { it.isNotBlank() && !it.startsWith("#") }.map { l -> l.trim().split(Regex("\\s+"), count).also { check(it.size == count) { "$file: $count words expected: $l" } } }

        fun read(file: Path): List<Known> = words(file, 5).map { (a, b, c, d, e) -> Known(a, b, c, d, e) }
    }
}

/** A line of `causes.txt`: `name ticket text`, and after ` ::: ` a pattern for the messages it explains, by which `--update-known` names the cause of a new finding. */
class Cause(val name: String, val ticket: String, val text: String, val pattern: Regex?) {
    companion object {
        fun read(file: Path): List<Cause> = Known.words(file, 3).map { (name, ticket, text) -> Cause(name, ticket, text.substringBefore(" ::: "), text.substringAfter(" ::: ", "").takeIf { it.isNotEmpty() }?.let { Regex(it) }) }
    }
}

/** The refusals that `docs/dialect.md` promises: a line of `documented.txt` is the heading there, ` ::: ` and a pattern for the message. They are counted, and are no findings. */
class Documented(val where: String, val pattern: Regex) {
    companion object {
        fun read(file: Path): List<Documented> = if (!Files.isRegularFile(file)) emptyList() else
            Files.readAllLines(file).filter { it.isNotBlank() && !it.startsWith("#") }.map { l -> l.split(" ::: ").also { check(it.size == 2) { "$file: `heading ::: pattern` expected: $l" } }.let { (a, b) -> Documented(a, Regex(b)) } }

        /** The entry of the first message of [o], when every message of it is documented. */
        fun of(o: Outcome, all: List<Documented>): Documented? =
            if (o.kind != Kind.REFUSED) null else o.detail.lines().map { m -> all.firstOrNull { it.pattern.containsMatchIn(m) } }.let { found -> if (null in found) null else found.first() }
    }
}

/** The [outcomes] of the programs [programs] and what the files of [dir] (`tests/compare`) know of them. */
private class Results(private val outcomes: Map<String, List<Outcome>>, private val programs: Map<String, Program>, private val dir: Path) {
    private val documented = Documented.read(dir.resolve("documented.txt"))
    private val known = Known.read(dir.resolve("known.txt"))
    private val causes = Cause.read(dir.resolve("causes.txt")).associateBy { it.name }
    private val promised = outcomes.values.mapNotNull { of -> Documented.of(of.last(), documented) }.groupingBy { it }.eachCount()
    private val findings = outcomes.flatMap { (name, of) -> of.filter { it.kind != Kind.SAME && it.kind != Kind.INVALID && Documented.of(it, documented) == null }.map { Finding(name, it) } }
    private val covered = findings.associateWith { f -> known.firstOrNull { it.covers(f) && it.cause in causes } }
    private val valid = outcomes.values.count { it[0].kind != Kind.INVALID }

    /** The findings that no line of `known.txt` covers. */
    val new = findings.filter { covered[it] == null }

    /** Whether nearly all programs are valid Kotlin: a comparison without programs finds nothing. */
    val enough get() = valid * 20 >= outcomes.size * 19

    fun cause(f: Finding) = causes.values.firstOrNull { it.pattern?.containsMatchIn(f.outcome.detail) == true }

    /** Writes every program with a finding into [to], with both outputs. */
    fun keep(to: Path) {
        to.toFile().deleteRecursively()
        Files.createDirectories(to)
        for (f in findings) {
            val base = "${f.program}-${f.build}"
            Files.writeString(to.resolve("${f.program}.kt"), programs.getValue(f.program).text)
            Files.writeString(to.resolve("$base.txt"), "${f.outcome.kind.text} (${f.signature})\n${f.outcome.detail}\n")
            if (f.outcome.jvm.isNotEmpty()) { Files.writeString(to.resolve("$base.jvm"), f.outcome.jvm); Files.writeString(to.resolve("$base.go"), f.outcome.go) }
        }
        for ((name, of) in outcomes) if (of[0].kind == Kind.INVALID) { Files.writeString(to.resolve("$name.invalid.kt"), programs.getValue(name).text); println("no valid program: $name ${of[0].detail.lines().first()}") }
    }

    fun updateKnown() {
        val lines = known.filter { k -> k.program !in outcomes } + findings.map { f -> Known(f.program, f.build, f.outcome.kind.name, covered[f]?.signature ?: f.signature, covered[f]?.cause ?: cause(f)?.name ?: "new") }
        Files.writeString(dir.resolve("known.txt"), "# P-797: the differences of the generated programs that are known (docs/release.md). Program, build, kind, signature, cause (causes.txt).\n" +
            lines.joinToString("") { "${it.program} ${it.build} ${it.kind} ${it.signature} ${it.cause}\n" })
    }

    fun print(seed: Long) {
        fun programs(of: Collection<Finding>) = of.map { it.program }.distinct().size
        val builds = listOf(false, true).map { prod -> outcomes.values.mapNotNull { of -> of.firstOrNull { it.prod == prod && it.kind != Kind.INVALID } }.groupingBy { it.kind }.eachCount() }
        println("%-32s %6s %6s".format("", "build", "--prod"))
        for (k in Kind.entries) if (k != Kind.INVALID) println("%-32s %6d %6d".format(k.text, builds[0][k] ?: 0, builds[1][k] ?: 0))
        println("not compared, ${Kind.INVALID.text}: ${outcomes.size - valid}")
        val printed = outcomes.values.flatMap { it[0].jvm.lines() }.filter { it.isNotEmpty() }
        println("printed on the JVM: ${printed.size} lines; ${printed.count { Regex("case\\d+: .*").matches(it) }} of ${printed.count { Regex("case\\d+ \\[.*").matches(it) }} cases end with an exception")
        for ((d, n) in promised.entries.sortedByDescending { it.value }) println("documented: $n programs, ${d.where}: ${d.pattern}")
        for ((cause, of) in findings.filter { covered[it] != null }.groupBy { causes.getValue(covered[it]!!.cause) }) println("known: ${cause.name}, ${programs(of)} programs: ${cause.ticket} ${cause.text}")
        val gone = known.filter { k -> k.program in outcomes && findings.none { k.covers(it) } }
        if (gone.isNotEmpty()) println("no longer so, take them out with --update-known: " + gone.joinToString { "${it.program} ${it.build} (${it.cause})" })
        val refused = programs(findings.filter { it.outcome.kind == Kind.REFUSED })
        val wrong = programs(findings.filter { it.outcome.kind != Kind.REFUSED })
        val asDocumented = promised.values.sum()
        println("release notes: $valid generated programs compared with JVM Kotlin (seed $seed): ${valid - wrong - refused - asDocumented} the same, $asDocumented refused as documented, $refused refused without need, $wrong different (${findings.mapNotNull { covered[it]?.cause }.distinct().size} known causes, ${programs(new)} programs new)")
        for ((text, of) in new.groupBy { "${it.outcome.kind.text}: " + Builds.normal(it.outcome).lines().take(2).joinToString(" / ").take(300) }.entries.sortedByDescending { it.value.size }) println("NEW ${of.size}x $text [${of.take(4).joinToString { it.program + " " + it.build }}]")
        if (!enough) println("NEW too few programs are valid Kotlin: the generator is broken")
    }
}

/**
 * P-797: generated programs on JVM Kotlin and on gokotlin, normal and `--prod` (docs/release.md "Comparison with JVM Kotlin").
 *
 * `[--seed <n>] [--programs <n>] [--from <index>] [--only <index>,<index>...] [--files <dir>] [--batch <n>] [--known <dir>] [--update-known] [--reduce] --work <dir> --rt <dir>`. The
 * programs `s<seed>p<index>` are the same on every machine; `--files` takes programs written by hand instead (variants of a finding: files with a `fun program()` and no package line).
 * Of the directory `--known`, `documented.txt` has the refusals that the dialect documents, `known.txt` the differences that are known, `causes.txt` the ticket of each cause. Exit 1 when
 * a program differs and no line covers it. `--reduce` makes the programs of the new findings small (`<work>/reduced`), `--update-known` writes `known.txt` again: a new finding gets the
 * cause whose pattern matches its message, or `new`, which no run accepts.
 */
fun main(args: Array<String>) {
    fun opt(name: String) = args.indexOf(name).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
    fun number(name: String, default: Int) = opt(name)?.takeIf { it.isNotBlank() }?.let { it.toIntOrNull() ?: run { System.err.println("$name $it: a number expected"); exitProcess(2) } } ?: default
    val seed = number("--seed", 1).toLong()
    val from = number("--from", 0)
    val indices = opt("--only")?.split(',')?.map { it.trim().toInt() } ?: (from until from + number("--programs", 1000))
    val work = Path.of(opt("--work") ?: "build/compare-jvm").toAbsolutePath()
    val start = System.nanoTime()

    Files.createDirectories(work)
    val generators = indices.associate { "s${seed}p%04d".format(it) to Generator(seed, it) }
    val files = opt("--files")?.let { dir -> Files.list(Path.of(dir)).use { of -> of.filter { it.toString().endsWith(".kt") }.sorted().toList() } }
    val programs = files?.map { Program(it.fileName.toString().removeSuffix(".kt"), Node(Type("File"), listOf(Files.readString(it)))) }?.associateBy { it.name }
        ?: generators.mapValues { it.value.program() }
    println("compare-jvm: ${programs.size} programs" + (if (files == null) " of seed $seed" else "") + ", ${programs.values.sumOf { it.text.lines().size }} lines, in $work")
    val fine = Builds(work, Path.of(opt("--rt") ?: "rt").toAbsolutePath()).use { builds ->
        val outcomes = LinkedHashMap<String, List<Outcome>>()
        for (some in programs.values.chunked(number("--batch", 250))) outcomes += builds.compare(some)
        println("seconds: " + builds.times.entries.joinToString { "${it.key} ${it.value / 1000}" } + "; all ${(System.nanoTime() - start) / 1_000_000_000}")
        val results = Results(outcomes, programs, Path.of(opt("--known") ?: "tests/compare").toAbsolutePath())
        results.keep(work.resolve("findings"))
        results.print(seed)
        val update = "--update-known" in args
        if (update) results.updateKnown()
        if ("--reduce" in args) Reducer(builds::compare, generators).reduce(results.new, programs, work.resolve("reduced"))
        results.enough && results.new.all { update && results.cause(it) != null }
    }
    exitProcess(if (fine) 0 else 1)
}

internal fun digest(text: String): String = MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).take(4).joinToString("") { "%02x".format(it) }
