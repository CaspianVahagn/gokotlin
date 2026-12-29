package gokotlin.tests

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.lang.management.ManagementFactory
import java.nio.file.Files
import java.nio.file.Path
import kotlin.concurrent.thread

/**
 * P-690: a golden run over several processes. The frontend compiles one case at a time per process (Q27), so one process leaves most of a machine idle. The parent starts
 * itself [jobs] times with `--shard <i>/<jobs>`; each child runs every [jobs]-th case of every root, with the same checks, and writes its results to a file; the parent puts
 * them back into case order and prints the one summary. A case without a result (its process crashed, or was killed) is a FAIL, never a missing line.
 */
class GoldenShards(private val jobs: Int, private val args: List<String>, private val dir: Path) {
    /** One root's cases that a child runs: the cases whose number in the root is `index` modulo `count`. */
    data class Shard(val index: Int, val count: Int) {
        fun has(position: Int) = position % count == index

        companion object {
            fun parse(text: String): Shard? = text.split('/').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 && it[1] > 0 && it[0] in 0 until it[1] }?.let { Shard(it[0], it[1]) }
        }
    }

    /** The results of one child: per root (its number on the command line) the results of its cases, and its direct calls ([GoldenRunner.directCalls]). */
    class Results(val cases: List<Pair<Int, CaseResult>>, val directCalls: Int)

    /** Runs the children and returns the results of [expected] (root number to case names), in that order, and the sum of the direct calls. */
    fun run(expected: List<Pair<Int, String>>, command: List<String> = ownCommand()): Results {
        Files.createDirectories(dir)
        val started = (0 until jobs).map { i ->
            val file = dir.resolve("results-$i")
            Files.deleteIfExists(file)
            val log = dir.resolve("log-$i").toFile()
            // stdin stays open: a child ends when it closes, so none outlives a killed parent
            file to log to ProcessBuilder(command + args + listOf("--shard", "$i/$jobs", "--results", file.toString())).redirectErrorStream(true).redirectOutput(log).start()
        }
        val hook = Thread { started.forEach { it.second.destroyForcibly() } }
        Runtime.getRuntime().addShutdownHook(hook)
        val ended = started.map { (files, p) -> Triple(files.first, files.second, p.waitFor()) }
        Runtime.getRuntime().removeShutdownHook(hook)
        val read = ended.map { (file, _, _) -> read(file) }
        val byName = read.flatMap { it.cases }.groupBy({ it.first to it.second.name }, { it.second })
        val problems = ended.withIndex().filter { it.value.third != 0 }.joinToString("\n") { (i, e) -> "process $i of $jobs ended with exit ${e.third}:\n" + e.second.readText().trim().takeLast(2000) }
        return Results(expected.map { (root, name) ->
            root to when (val r = byName[root to name]?.singleOrNull()) {
                null -> CaseResult(name, Status.FAIL, FailKind.COMPILE, "runner", "${byName[root to name]?.size ?: 0} results instead of one from the $jobs processes of the run. $problems".trim())
                else -> r
            }
        }, read.sumOf { it.directCalls })
    }

    companion object {
        private const val CHILD_HEAP = "-Xmx2500m"

        /** The number of processes when none is given: one per four processors and per 5 GB of memory that is available now, at most four. */
        fun defaultJobs(processors: Int = Runtime.getRuntime().availableProcessors(), availableKb: Long? = availableMemoryKb()): Int =
            minOf(processors / 4, availableKb?.let { (it / (5L shl 20)).toInt() } ?: 1, 4).coerceAtLeast(1)

        /** `MemAvailable` of Linux; null elsewhere. */
        private fun availableMemoryKb(): Long? = runCatching {
            Files.readAllLines(Path.of("/proc/meminfo")).firstOrNull { it.startsWith("MemAvailable:") }?.filter { it.isDigit() }?.toLong()
        }.getOrNull()

        private fun ownCommand(): List<String> {
            val own = ManagementFactory.getRuntimeMXBean().inputArguments
            return listOf(Path.of(System.getProperty("java.home"), "bin", "java").toString()) + own + (if (own.none { it.startsWith("-Xmx") }) listOf(CHILD_HEAP) else emptyList()) +
                listOf("-cp", System.getProperty("java.class.path"), "gokotlin.tests.GoldenRunnerKt")
        }

        /** In a child: ends the process when the parent is gone. */
        fun endWithParent() {
            thread(isDaemon = true, name = "parent") {
                val _ = runCatching { while (System.`in`.read() >= 0) { /* until the end of the input */ } }
                Runtime.getRuntime().halt(3)
            }
        }

        fun write(file: Path, results: Results) {
            // the name appears only when the file is complete
            val part = file.resolveSibling("${file.fileName}.part")
            DataOutputStream(Files.newOutputStream(part).buffered()).use { out ->
                fun text(s: String) { val b = s.toByteArray(); out.writeInt(b.size); out.write(b) }
                out.writeInt(results.directCalls)
                for ((root, r) in results.cases) { out.writeInt(root); text(r.name); text(r.status.name); text(r.kind?.name.orEmpty()); text(r.stage); text(r.detail) }
            }
            Files.move(part, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }

        fun read(file: Path): Results {
            if (!Files.isRegularFile(file)) return Results(emptyList(), 0)
            DataInputStream(Files.newInputStream(file).buffered()).use { inp ->
                fun text(): String = String(ByteArray(inp.readInt()).also { inp.readFully(it) })
                val direct = inp.readInt()
                val cases = ArrayList<Pair<Int, CaseResult>>()
                while (true) {
                    val root = try { inp.readInt() } catch (_: EOFException) { break }
                    cases += root to CaseResult(text(), Status.valueOf(text()), text().takeIf { it.isNotEmpty() }?.let { FailKind.valueOf(it) }, text(), text())
                }
                return Results(cases, direct)
            }
        }
    }
}
