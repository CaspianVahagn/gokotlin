package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-239 (GK-084, GK-093): the package arguments of `gokt test -- ...` and the hint for a `go.work` that does not list the project. */
class GoTestArgsTest {
    @Test
    fun `a package pattern after -- replaces the default, flags and their values are no packages`() {
        // args after `gokt test --` -> the packages go test reads in them
        val cases = listOf(
            listOf<String>() to listOf(),
            listOf("-count=1", "-race", "./gen/a/") to listOf("./gen/a/"),
            listOf("-run", "X") to listOf(),
            listOf("-run", "X", "-v") to listOf(),
            listOf("-count", "1", "./gen/a/", "./gen/b/...") to listOf("./gen/a/", "./gen/b/..."),
            listOf("./gen/a/", "-v") to listOf("./gen/a/"),
            listOf("-v", "./gen/a/", "-run", "TestX") to listOf("./gen/a/"),
            listOf("-tags", "a,b", "-timeout", "1m", "-bench", ".", "-o", "out.test") to listOf(),
            listOf("-test.run", "X", "-test.count", "2") to listOf(),
            listOf("-run=X", "example.com/app/gen/...") to listOf("example.com/app/gen/..."),
            listOf("--run", "X", "--count=1", "./gen/a") to listOf("./gen/a"),
            listOf("-race", "-short", "-failfast", "-cover", "-json", "./gen/a") to listOf("./gen/a"),
            listOf("-vet", "off", "-shuffle", "on", "-coverpkg", "./...", "-covermode", "atomic") to listOf(),
            // a run of packages ends at the next flag: a later non-flag is an argument of the test binary
            listOf("./gen/a", "-v", "./gen/b") to listOf("./gen/a"),
            // `--`, `-args` and everything after them go to the test binary
            listOf("-v", "--", "./gen/a") to listOf(),
            listOf("-args", "./gen/a") to listOf(),
            listOf("./gen/a", "-args", "./gen/b") to listOf("./gen/a"),
            // a flag of the test program itself ends the package list; its separate value is not a package
            listOf("-myflag", "value") to listOf(),
            listOf("-myflag=value", "./gen/a") to listOf(),
            listOf("./gen/a", "-myflag", "value", "-v") to listOf("./gen/a"),
            // a value flag takes the next argument whatever it looks like
            listOf("-run", "-v", "./gen/a") to listOf("./gen/a"),
            listOf("-run", "./gen/a") to listOf(),
        )
        for ((args, packages) in cases) assertEquals(packages, GoTestArgs.packages(args), "$args")
    }

    @Test
    fun `the go test command keeps the default package pattern in front only when no package is given`() {
        assertEquals(listOf("go", "test", "-count=1", "-race", "./gen/a/"), Gokt.goTestCommand(emptyList(), listOf("-count=1", "-race", "./gen/a/")))
        assertEquals(listOf("go", "test", "./...", "-run", "X"), Gokt.goTestCommand(emptyList(), listOf("-run", "X")))
        assertEquals(listOf("go", "test", "./..."), Gokt.goTestCommand(emptyList(), emptyList()))
        assertEquals(listOf("go", "test", "-tags=a,b", "./...", "-v"), Gokt.goTestCommand(listOf("a", "b"), listOf("-v")))
        assertEquals(listOf("go", "test", "-tags=a", "./gen/x"), Gokt.goTestCommand(listOf("a"), listOf("./gen/x")))
        // before -args, so go test still reads ./... as the packages
        assertEquals(listOf("go", "test", "./...", "-args", "-myflag"), Gokt.goTestCommand(emptyList(), listOf("-args", "-myflag")))
    }

    private fun write(file: Path, text: String): Path { Files.createDirectories(file.parent); Files.writeString(file, text); return file }

    @Test
    fun `a go_work above the project that does not use it is a warning with the line to add, a listed project or none is no warning`(@TempDir tmp: Path) {
        val ws = tmp.resolve("ws")
        val work = write(ws.resolve("go.work"), "go 1.26\n\nuse .\nuse (\n\t./apps/one\n\t\"./apps/two\" // quoted\n)\n")
        for (p in listOf("", "apps/one", "apps/two", "examples/custom-sentinel")) write(ws.resolve(p).resolve("go.mod"), "module example.com/x\n\ngo 1.26\n")
        val noEnv = emptyMap<String, String>()

        val hint = Gokt.goWorkHint(ws.resolve("examples/custom-sentinel"), noEnv)
        assertTrue(hint != null && hint.contains("$work does not use this project") && hint.contains("`use ./examples/custom-sentinel`"), hint)
        assertTrue(hint!!.contains("main module ... does not contain package"), hint)
        assertNull(Gokt.goWorkHint(ws, noEnv), "use .")
        assertNull(Gokt.goWorkHint(ws.resolve("apps/one"), noEnv), "a use block")
        assertNull(Gokt.goWorkHint(ws.resolve("apps/two"), noEnv), "quoted, with a comment")
        assertNull(Gokt.goWorkHint(ws.resolve("apps/one/../two"), noEnv), "the project path is normalized")
        assertNull(Gokt.goWorkHint(tmp.resolve("alone"), noEnv), "no go.work")
        assertEquals("use ./examples/custom-sentinel", Regex("`(use [^`]+)`").find(hint)!!.groupValues[1])

        // GOWORK: off is no workspace, an absolute path is that file (also outside the project's parents), auto is the search
        assertNull(Gokt.goWorkHint(ws.resolve("examples/custom-sentinel"), mapOf("GOWORK" to "off")))
        assertTrue(Gokt.goWorkHint(ws.resolve("examples/custom-sentinel"), mapOf("GOWORK" to "auto"))!!.contains("`use ./examples/custom-sentinel`"))
        val other = write(tmp.resolve("elsewhere/go.work"), "go 1.26\n\nuse ../ws/apps/one\n")
        assertNull(Gokt.goWorkHint(ws.resolve("apps/one"), mapOf("GOWORK" to other.toString())), "listed with ../")
        val viaOther = Gokt.goWorkHint(ws.resolve("apps/two"), mapOf("GOWORK" to other.toString()))
        assertTrue(viaOther != null && viaOther.contains("$other does not use this project") && viaOther.contains("`use ../ws/apps/two`"), viaOther)
        assertNull(Gokt.goWorkHint(ws.resolve("examples/custom-sentinel"), mapOf("GOWORK" to "relative/go.work")), "Go refuses a relative GOWORK")
        assertNull(Gokt.goWorkHint(ws.resolve("examples/custom-sentinel"), mapOf("GOWORK" to tmp.resolve("missing/go.work").toString())))

        // the nearest go.work decides, as for the Go tools; the file at the project root itself counts too
        write(ws.resolve("examples/go.work"), "go 1.26\n\nuse ./custom-sentinel\n")
        assertNull(Gokt.goWorkHint(ws.resolve("examples/custom-sentinel"), noEnv))
        write(ws.resolve("apps/one/go.work"), "go 1.26\n\nuse ./sub\n")
        assertTrue(Gokt.goWorkHint(ws.resolve("apps/one"), noEnv)!!.contains("`use .`"))
        assertEquals("go 1.26\n\nuse .\nuse (\n\t./apps/one\n\t\"./apps/two\" // quoted\n)\n", Files.readString(work), "go.work is not changed")
    }
}
