package gokotlin.tests

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * Each FAIL kind of the golden flow is proven by a deliberately broken fixture in `src/test/resources/fixtures`
 * (not part of tests/golden). The gofmt and vet fixtures are valid Kotlin: the generated Go is tampered with
 * after compilation, since our own output is always gofmt-clean.
 */
class GoldenRunnerTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is tests/runner
    private val fixtures: Path = Path.of("src/test/resources/fixtures").toAbsolutePath()

    private fun runner(work: Path, golden: Path = fixtures, update: Boolean = false) =
        GoldenRunner(golden, work, repo.resolve("rt"), update, afterCompile = { c, files ->
            when (c.name) {
                "fail_gofmt" -> files.forEach { Files.writeString(it, Files.readString(it).replace("\t", "    ")) }
                "fail_vet", "pass_vet" -> files.forEach { Files.writeString(it, Files.readString(it).replace("fmt.Println(\"v\")", "fmt.Printf(\"%d\\n\", \"v\")")) }
            }
        })

    private fun one(work: Path, name: String) = runner(work).runAll(name).single()

    private fun assertFail(work: Path, name: String, kind: FailKind) {
        val r = one(work, name)
        assertEquals(Status.FAIL, r.status, "$name: ${r.detail}")
        assertEquals(kind, r.kind, "$name: ${r.detail}")
    }

    @Test fun `compile error without err file is FAIL compile`(@TempDir w: Path) = assertFail(w, "fail_compile", FailKind.COMPILE)
    @Test fun `diagnostics differing from err file is FAIL diag diff`(@TempDir w: Path) = assertFail(w, "fail_diag", FailKind.DIAG_DIFF)
    @Test fun `unformatted Go is FAIL gofmt`(@TempDir w: Path) = assertFail(w, "fail_gofmt", FailKind.GOFMT)
    @Test fun `go vet findings are FAIL vet`(@TempDir w: Path) = assertFail(w, "fail_vet", FailKind.VET)
    @Test fun `warnings differing from the warn file of a case that compiles are FAIL diag diff (P-293)`(@TempDir w: Path) = assertFail(w, "fail_warn", FailKind.DIAG_DIFF)
    @Test fun `a vet file whose findings go vet does not report is FAIL vet (P-293)`(@TempDir w: Path) = assertFail(w, "fail_vet_clean", FailKind.VET)
    @Test fun `stale expected go is FAIL golden diff`(@TempDir w: Path) = assertFail(w, "fail_golden", FailKind.GOLDEN_DIFF)
    @Test fun `non-zero exit is FAIL runtime`(@TempDir w: Path) = assertFail(w, "fail_runtime", FailKind.RUNTIME)
    @Test fun `panic without the expected kt line is FAIL trace`(@TempDir w: Path) = assertFail(w, "fail_trace", FailKind.TRACE)
    @Test fun `an escape file that go build -gcflags=-m contradicts is FAIL escape (P-331)`(@TempDir w: Path) = assertFail(w, "fail_escape", FailKind.ESCAPE)
    @Test fun `wrong stdout is FAIL stdout diff`(@TempDir w: Path) = assertFail(w, "fail_stdout", FailKind.STDOUT_DIFF)
    @Test fun `a go test that passes although the case says fail is FAIL trace`(@TempDir w: Path) = assertFail(w, "fail_gotest", FailKind.TRACE)

    @Test
    fun `passing cases pass, including negative, panic, multi-file, go test (P-45), warn and vet (P-293), escape (P-331) ones`(@TempDir w: Path) {
        for (name in listOf("pass_ok", "pass_err", "pass_panic", "pass_dir", "pass_gotest", "pass_warn", "pass_vet", "pass_escape")) {
            val r = one(w, name)
            assertEquals(Status.PASS, r.status, "$name: ${r.detail}")
        }
    }

    @Test
    fun `delve transcript lacking an expected line is FAIL delve, or SKIP when dlv is missing`(@TempDir w: Path) {
        val r = one(w, "fail_delve")
        if (GoTool.findDlv() == null) {
            assertEquals(Status.SKIP, r.status, r.detail)
            assertTrue("dlv not found" in r.detail)
        } else {
            assertEquals(Status.FAIL, r.status, r.detail)
            assertEquals(FailKind.DELVE, r.kind, r.detail)
            assertTrue("this line is never printed" in r.detail, r.detail)
        }
    }

    @Test
    fun `tests-debug cases pass (or skip only the Delve stage without dlv)`(@TempDir w: Path) {
        val results = GoldenRunner(repo.resolve("tests/debug"), w, repo.resolve("rt")).runAll()
        assertTrue(results.map { it.name }.containsAll(listOf("fib", "panic")), results.map { it.name }.toString())
        for (r in results) {
            assertTrue(r.status == Status.PASS || r.status == Status.SKIP && GoTool.findDlv() == null, "${r.name}: ${r.status} ${r.detail}")
        }
    }

    @Test
    fun `skip is reported with its reason and never counts as pass`(@TempDir w: Path) {
        val r = one(w, "skip_me")
        assertEquals(Status.SKIP, r.status)
        assertEquals("waiting for S0-07", r.detail)
        assertTrue("1 skipped" in GoldenRunner.summary(listOf(r)))
        assertTrue("0 passed" in GoldenRunner.summary(listOf(r)))
    }

    @Test
    fun `all cases run in parallel and results come back sorted by name`(@TempDir w: Path) {
        val results = runner(w).runAll()
        assertEquals(results.map { it.name }.sorted(), results.map { it.name })
        assertTrue(results.size >= 13)
        assertTrue(results.any { it.status == Status.FAIL })
        assertEquals(results.map { it.name to it.status }, runner(w).runAll().map { it.name to it.status })
    }

    @Test
    fun `update-golden rewrites go files and nothing else`(@TempDir w: Path, @TempDir golden: Path) {
        for (n in listOf("fail_golden.kt", "fail_golden.out", "fail_golden.go")) Files.copy(fixtures.resolve(n), golden.resolve(n))
        fun snapshot() = Files.list(golden).use { s -> s.toList() }.sorted().associate { it.fileName.toString() to Files.readString(it) }
        val before = snapshot()
        val r = runner(w, golden, update = true).runAll("fail_golden").single()
        assertEquals(Status.PASS, r.status, r.detail)
        val after = snapshot()
        assertEquals(before.keys, after.keys)
        assertEquals(before.filterKeys { it != "fail_golden.go" }, after.filterKeys { it != "fail_golden.go" })
        assertTrue(after.getValue("fail_golden.go").startsWith("// Code generated by gokotlin. DO NOT EDIT."))
        // and the rewritten golden now matches without --update-golden
        assertEquals(Status.PASS, runner(w, golden).runAll("fail_golden").single().status)
    }

    @Test
    fun `summary lists FAIL kinds and details`() {
        val s = GoldenRunner.summary(listOf(CaseResult("a", Status.FAIL, FailKind.VET, "vet", "boom"), CaseResult("b", Status.PASS, null, "stdout")))
        assertTrue("FAIL (vet)" in s)
        assertTrue("boom" in s)
        assertFalse("FAIL (vet)" in s.lines().last { it.startsWith("b ") })
    }
}
