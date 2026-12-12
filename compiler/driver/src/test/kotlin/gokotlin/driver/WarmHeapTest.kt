package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.lang.management.ManagementFactory
import java.nio.file.Path

/**
 * P-249 (Q612): a warm compiler (the daemon of `gokt serve`, `ServeMain`, ADR-0032) compiles one build after the other in one JVM, so nothing of a finished compile may stay reachable: not its FIR,
 * its light trees or its IR. Compiles a set of golden cases [ROUNDS] times in this JVM through [Driver.compile] (frontend, lowerings, Go, gofmt, write) and fails when the heap in
 * use after a full collection grows by more than [BOUND_MB] per round between the third round and the last (rounds 1 and 2 load classes and fill the JIT's and the
 * compiler's process-wide caches). Before the fix (`HoistedNames` held its locals strongly) every round kept about 17 MB: the IR of a compile and, through it, the FIR and
 * the light trees of the whole module with the stdlib (33 MB after round 1, 149 MB after round 8; 17 MB flat since).
 *
 * The cases cover the backend's process-wide registries (`HoistedNames`, `FusedLocals`, `NestedClasses`): collection chains assigned to a `val` (P-138), fused chains (P-142),
 * nested classes, exceptions, lambdas and generics; and the two failures, a frontend error and gokotlin diagnostics after the lowerings, which end a compile half-way. About 40 s;
 * not part of `:compiler:driver:test`: run `./gradlew :compiler:driver:leakTest` (also run by `releaseDryRun`).
 */
class WarmHeapTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver

    /** Golden case to the exit code of its compile (1: diagnostics). */
    private val cases = linkedMapOf(
        "collection_chain" to 0, "collection_fusion" to 0, "nested_class" to 0, "exceptions_basic" to 0, "lambdas" to 0, "generics" to 0,
        "sealed_missing" to 1, // a frontend error
        "collections_unsupported" to 1, // gokotlin diagnostics after the lowerings
    )

    /** The heap in use after full collections, in MB: collected until two readings agree within 1 MB (a weak or soft reference may need a second cycle). */
    private fun liveMb(): Long {
        val memory = ManagementFactory.getMemoryMXBean()
        var last = Long.MAX_VALUE
        repeat(6) {
            System.gc()
            val now = memory.heapMemoryUsage.used shr 20
            if (kotlin.math.abs(now - last) <= 1) return now
            last = now
        }
        return last
    }

    @Test
    fun `the retained heap does not grow across compilations in one JVM`(@TempDir dir: Path) {
        val live = ArrayList<Long>()
        repeat(ROUNDS) { round ->
            for ((c, code) in cases) {
                val result = Driver.compile(listOf(repo.resolve("tests/golden/$c/$c.kt")), dir.resolve("out-$c"), repo)
                assertEquals(code, result.exitCode, "$c: ${result.diagnostics}")
            }
            live += liveMb()
            println("WarmHeapTest round ${round + 1}: ${live.last()} MB in use after a full collection")
        }
        val perRound = (live.last() - live[2]).toDouble() / (ROUNDS - 3)
        assertTrue(perRound <= BOUND_MB, "the heap after a full collection grows by ${"%.1f".format(perRound)} MB per round of ${cases.size} compiles (bound $BOUND_MB MB): $live")
    }

    private companion object {
        const val ROUNDS = 8
        const val BOUND_MB = 2.0
    }
}
