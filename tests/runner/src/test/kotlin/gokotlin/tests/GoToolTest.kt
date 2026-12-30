package gokotlin.tests

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** [GoTool.run] (P-834): what a case sees is what `go run .` showed, and no linked program stays in the Go build cache. */
class GoToolTest {
    // a module name of its own: the cache names a program after its module
    private val module = "gotoolprobe${System.nanoTime()}"

    private fun module(dir: Path, main: String, pkg: String = "main"): Path {
        Files.writeString(dir.resolve("go.mod"), "module $module\n\ngo 1.26\n")
        Files.writeString(dir.resolve("main.go"), "package $pkg\n\n$main\n")
        return dir
    }

    private fun cached(): List<Path> {
        val cache = Path.of(GoTool.exec(Path.of("."), "go", "env", "GOCACHE").stdout.trim())
        return Files.find(cache, 3, { p, _ -> p.fileName.toString() == module }).use { it.toList() }
    }

    @Test
    fun `a program keeps its output, runs in the directory and leaves no binary`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("data.txt"), "from the directory")
        val r = GoTool.run(module(dir, "import \"os\"\n\nfunc main() {\n\tb, _ := os.ReadFile(\"data.txt\")\n\tos.Stdout.Write(b)\n\tos.Stderr.WriteString(\"err\\n\")\n}"))
        assertEquals(0, r.exit, r.stderr)
        assertEquals("from the directory", r.stdout)
        assertEquals("err\n", r.stderr)
        assertFalse(Files.exists(dir.resolve("_run")))
        assertEquals(emptyList<Path>(), cached())
    }

    @Test
    fun `another exit code is 1 and exit status N on stderr, as for go run`(@TempDir dir: Path) {
        val r = GoTool.run(module(dir, "import \"os\"\n\nfunc main() {\n\tos.Stderr.WriteString(\"bye\\n\")\n\tos.Exit(3)\n}"))
        assertEquals(1, r.exit)
        assertEquals("bye\nexit status 3\n", r.stderr)
        assertFalse(Files.exists(dir.resolve("_run")))
    }

    @Test
    fun `Go that does not compile gives the messages of the compiler and no exit status line`(@TempDir dir: Path) {
        val r = GoTool.run(module(dir, "func main() { missing() }"))
        assertEquals(1, r.exit)
        assertTrue("undefined: missing" in r.stderr, r.stderr)
        assertFalse("exit status" in r.stderr, r.stderr)
        assertFalse(Files.exists(dir.resolve("_run")))
    }

    @Test
    fun `a package that is not main fails`(@TempDir dir: Path) {
        assertEquals(1, GoTool.run(module(dir, "func F() {}", pkg = "lib")).exit)
    }

    @Test
    fun `a program that does not end is stopped and its binary deleted`(@TempDir dir: Path) {
        val r = GoTool.run(module(dir, "import \"time\"\n\nfunc main() { time.Sleep(time.Hour) }"), timeoutSeconds = 20)
        assertTrue(r.timedOut)
        assertFalse(Files.exists(dir.resolve("_run")))
    }
}
