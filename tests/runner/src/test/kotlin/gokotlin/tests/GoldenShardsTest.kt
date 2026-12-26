package gokotlin.tests

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-690: no case of a split golden run is lost, whatever happens to a process. The children are shell scripts here. */
class GoldenShardsTest {
    private val cases = listOf(0 to "a", 0 to "b", 0 to "c", 1 to "a", 1 to "d")

    /** A command whose child number i copies the file `child-<i>` of [dir] to its `--results` and exits with [exit] of i. */
    private fun children(dir: Path, exit: (Int) -> Int = { 0 }): List<String> {
        val script = dir.resolve("child.sh")
        val exits = (0..3).joinToString("\n") { "[ \"\$i\" = $it ] && code=${exit(it)}" }
        Files.writeString(script, "while [ \$# -gt 0 ]; do case \$1 in --shard) i=\${2%/*};; --results) out=\$2;; esac; shift; done\necho \"child \$i\"\n$exits\n[ -f \"$dir/child-\$i\" ] && cp \"$dir/child-\$i\" \"\$out\"\nexit \$code\n")
        return listOf("sh", script.toString())
    }

    private fun pass(root: Int, name: String, detail: String = "") = root to CaseResult(name, Status.PASS, null, "stdout", detail)

    @Test fun `every case is in exactly one shard`() {
        val shards = (0..2).map { GoldenShards.Shard(it, 3) }
        for (i in 0..20) assertEquals(1, shards.count { it.has(i) }, "case $i")
        assertEquals(GoldenShards.Shard(1, 3), GoldenShards.Shard.parse("1/3"))
        for (bad in listOf("3/3", "-1/3", "1", "a/b", "0/0")) assertNull(GoldenShards.Shard.parse(bad), bad)
    }

    @Test fun `the results come back in case order with their details and the sum of the direct calls`(@TempDir w: Path) {
        val fail = CaseResult("b", Status.FAIL, FailKind.GOLDEN_DIFF, "golden", "first difference at line 3:\n  expected: ü\t" + "x".repeat(100_000))
        GoldenShards.write(w.resolve("child-0"), GoldenShards.Results(listOf(pass(0, "a"), pass(0, "c"), pass(1, "d")), 4))
        GoldenShards.write(w.resolve("child-1"), GoldenShards.Results(listOf(0 to fail, 1 to CaseResult("a", Status.SKIP, null, "skip", "why")), 3))
        val r = GoldenShards(2, emptyList(), w.resolve("s")).run(cases, children(w))
        assertEquals(cases, r.cases.map { it.first to it.second.name })
        assertEquals(listOf("PASS", "FAIL", "PASS", "SKIP", "PASS"), r.cases.map { it.second.status.name })
        assertEquals(fail.detail, r.cases[1].second.detail)
        assertEquals(FailKind.GOLDEN_DIFF, r.cases[1].second.kind)
        assertEquals(7, r.directCalls)
    }

    @Test fun `the cases of a process that wrote no results fail with its output`(@TempDir w: Path) {
        GoldenShards.write(w.resolve("child-0"), GoldenShards.Results(listOf(pass(0, "a"), pass(0, "c"), pass(1, "d")), 0))
        val r = GoldenShards(2, emptyList(), w.resolve("s")).run(cases, children(w) { if (it == 1) 137 else 0 })
        assertEquals(listOf("b", "a"), r.cases.filter { it.second.status == Status.FAIL }.map { it.second.name })
        val detail = r.cases[1].second.detail
        assertTrue("process 1 of 2 ended with exit 137" in detail && "child 1" in detail, detail)
    }

    @Test fun `a case that a process left out or ran twice fails, and results of an earlier run do not count`(@TempDir w: Path) {
        GoldenShards.write(w.resolve("child-0"), GoldenShards.Results(listOf(pass(0, "a"), pass(0, "a"), pass(0, "c"), pass(1, "d")), 0))
        Files.createDirectories(w.resolve("s"))
        GoldenShards.write(w.resolve("s/results-1"), GoldenShards.Results(listOf(pass(0, "b"), pass(1, "a")), 0))
        val r = GoldenShards(2, emptyList(), w.resolve("s")).run(cases, children(w))
        assertEquals(listOf("FAIL", "FAIL", "PASS", "FAIL", "PASS"), r.cases.map { it.second.status.name })
    }

    @Test fun `the number of processes follows processors and memory`() {
        val gb = 1L shl 20
        assertEquals(3, GoldenShards.defaultJobs(16, 16 * gb))
        assertEquals(4, GoldenShards.defaultJobs(32, 64 * gb))
        assertEquals(1, GoldenShards.defaultJobs(16, 6 * gb))
        assertEquals(1, GoldenShards.defaultJobs(2, 64 * gb))
        assertEquals(1, GoldenShards.defaultJobs(16, null))
    }
}
