package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-493: `gokt-jvm build` says what the native gokt says about the `rt` of `go.mod` (the messages of the launcher's RtCheckTest). */
class RtVersionTest {
    private val repo: Path = Path.of(System.getProperty("gokt.repoRoot"))
    private val rt = "github.com/CaspianVahagn/gokotlin/rt"
    private val compiler = BuildInfo.goVersion

    private fun project(dir: Path, goMod: String): Path {
        Files.writeString(dir.resolve("go.mod"), "module example.com/rtv\n\ngo 1.26\n$goMod")
        Files.writeString(Files.createDirectories(dir.resolve("src/main/kotlin")).resolve("Main.kt"), "fun main() {\n    println(1)\n}\n")
        return dir
    }

    private fun build(dir: Path): Pair<Int, String> {
        // P-838: GOPROXY=off. The compiler's own `rt` without a replace is not tagged yet while its release is tested, and a request for it is remembered by proxy.golang.org as "not there"
        val (code, _, err) = TestBuild.gokt(dir, "build", bindDir = repo.resolve("bind"), env = System.getenv() + ("GOPROXY" to "off"))
        return code to err
    }

    @Test
    fun `an older rt stops the build with both versions and the command`(@TempDir dir: Path) {
        val (code, err) = build(project(dir, "\nrequire $rt v0.1.0\n"))
        assertEquals(1, code, err)
        assertTrue(err.contains("gokt: go.mod requires $rt v0.1.0, older than this compiler (gokt $compiler): run `go get $rt@$compiler`\n"), err)
        assertFalse(Files.exists(dir.resolve("gen")), err)
    }

    @Test
    fun `a newer rt is a warning and the build goes on`(@TempDir dir: Path) {
        // no go.sum and no such version: the type check after the compile cannot run, which is not this test's subject
        val (_, err) = build(project(dir, "\nrequire $rt v99.0.0\n"))
        assertTrue(err.contains("gokt: warning: go.mod requires $rt v99.0.0, newer than this compiler (gokt $compiler): update gokt, or run `go get $rt@$compiler`\n"), err)
        assertTrue(Files.isRegularFile(dir.resolve("gen/cmd/rtv/Main.go")), err)
    }

    @Test
    fun `the same version, a replace and no rt line say nothing`(@TempDir tmp: Path) {
        val cases = mapOf(
            "same" to "\nrequire $rt $compiler\n",
            "replace" to "\nrequire $rt v0.0.0\n\nreplace $rt => ${repo.resolve("rt")}\n",
            "none" to "",
        )
        for ((name, goMod) in cases) {
            val (_, err) = build(project(Files.createDirectories(tmp.resolve(name)), goMod))
            assertFalse(err.contains("than this compiler"), "$name: $err")
        }
    }
}
