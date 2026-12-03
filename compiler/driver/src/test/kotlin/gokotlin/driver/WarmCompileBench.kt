package gokotlin.driver

import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-49 step 1 (research spike): how long does a compile take in a warm JVM? Compiles one case N times in one JVM and prints the wall time of every iteration and
 * of the series. Run: `GOKT_WARM_BENCH=20 ./gradlew :compiler:driver:test --tests '*WarmCompileBench*' -i`. Not a regression test: skipped unless the variable is set.
 */
@EnabledIfEnvironmentVariable(named = "GOKT_WARM_BENCH", matches = "\\d+")
class WarmCompileBench {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize()
    private val n = System.getenv("GOKT_WARM_BENCH").toInt()
    private fun ms(nanos: Long) = nanos / 1_000_000

    private fun series(title: String, run: () -> Unit) {
        val times = ArrayList<Long>()
        repeat(n) { val t = System.nanoTime(); run(); times += System.nanoTime() - t }
        val sorted = times.sorted()
        val tail = times.drop(5).sorted()
        println("BENCH $title: wall ms per iteration = ${times.map(::ms)}")
        println("BENCH $title: first ${ms(times.first())} ms, median of iterations 6.. ${ms(tail[tail.size / 2])} ms, min ${ms(sorted.first())} ms")
    }

    @Test
    fun bench(@TempDir dir: Path) {
        val fib = repo.resolve("tests/golden/fib/fib.kt")
        val empty = dir.resolve("Empty.kt").also { Files.writeString(it, "fun main() {}\n") }
        series("stdlib only (empty main)") { FrontendBridge.analyze(listOf(empty), FrontendOptions(root = repo)) }
        series("frontend of golden fib") { FrontendBridge.analyze(listOf(fib), FrontendOptions(root = repo)) }
        series("Driver.compile of golden fib (frontend, lowerings, Go, gofmt)") { Driver.compile(listOf(fib), dir.resolve("out"), repo) }
        val http = repo.resolve("tests/golden/go_transitive/go_transitive.kt")
        val stubs = GoBindings(repo.resolve("bind"), dir.resolve("work"), null, true).stubsFor("t", listOf(http))
        val lines = stubs.sumOf { Files.readAllLines(it).size }
        println("BENCH go_transitive stubs: ${stubs.size} files, $lines lines")
        series("Driver.compile of go_transitive (net/http + transitive stubs)") { Driver.compile(listOf(http), dir.resolve("out2"), repo, stubs = stubs) }
        val rt = Runtime.getRuntime(); System.gc()
        println("BENCH heap used after the series and a gc: ${(rt.totalMemory() - rt.freeMemory()) / 1_000_000} MB")
    }
}
