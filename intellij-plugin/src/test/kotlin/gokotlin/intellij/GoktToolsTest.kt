package gokotlin.intellij

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/** P-94: detection order of gokt, go and dlv with temp dirs standing in for the home directory and system dirs, and the launch command line. */
class GoktToolsTest {
    private val root: Path = Files.createTempDirectory("gokt-tools")
    private val home: Path = Files.createDirectories(root.resolve("home"))
    private val sys: Path = Files.createDirectories(root.resolve("usr-local-go-bin"))

    @After
    fun cleanup() { root.toFile().deleteRecursively() }

    private fun exe(dir: Path, name: String): String {
        Files.createDirectories(dir)
        val f = dir.resolve(name)
        Files.writeString(f, "#!/bin/sh\n")
        f.toFile().setExecutable(true)
        return f.toString()
    }

    private fun ctx(path: String = "", env: Map<String, String> = emptyMap(), gopath: String? = null) =
        ToolContext(path, env, home, false, listOf(sys.toString()), { gopath })

    // ---- gokt -------------------------------------------------------------------------------------------------------------------------------

    @Test
    fun `gokt - the setting beats PATH, PATH beats the fallbacks`() {
        val onPath = exe(root.resolve("pathbin"), "gokt")
        val local = exe(home.resolve(".local/bin"), "gokt")
        val set = exe(root.resolve("mine"), "gokt")
        assertEquals(set, GoktTools.findGokt(set, null, ctx(root.resolve("pathbin").toString())).path)
        assertEquals(onPath, GoktTools.findGokt("", null, ctx(root.resolve("pathbin").toString())).path)
        assertEquals(local, GoktTools.findGokt("", null, ctx("")).path)
    }

    @Test
    fun `gokt - fallback order GOKT_INSTALL_DIR, local bin, GOBIN, GOPATH bin, home go bin, checkout`() {
        val checkout = Files.createDirectories(root.resolve("checkout/sub/project"))
        val jvm = exe(root.resolve("checkout/cli/build/install/gokt/bin"), "gokt-jvm")
        val homeGo = exe(home.resolve("go/bin"), "gokt")
        assertEquals(homeGo, GoktTools.findGokt("", checkout, ctx()).path)
        val gopath = exe(root.resolve("gp/bin"), "gokt")
        assertEquals(gopath, GoktTools.findGokt("", checkout, ctx(env = mapOf("GOPATH" to root.resolve("gp").toString()))).path)
        val gobin = exe(root.resolve("gobin"), "gokt")
        assertEquals(gobin, GoktTools.findGokt("", checkout, ctx(env = mapOf("GOPATH" to root.resolve("gp").toString(), "GOBIN" to root.resolve("gobin").toString()))).path)
        val local = exe(home.resolve(".local/bin"), "gokt")
        assertEquals(local, GoktTools.findGokt("", checkout, ctx(env = mapOf("GOBIN" to root.resolve("gobin").toString()))).path)
        val install = exe(root.resolve("instdir"), "gokt")
        assertEquals(install, GoktTools.findGokt("", checkout, ctx(env = mapOf("GOKT_INSTALL_DIR" to root.resolve("instdir").toString()))).path)
        // the checkout is the last resort
        home.resolve("go/bin/gokt").toFile().delete(); home.resolve(".local/bin/gokt").toFile().delete()
        assertEquals(jvm, GoktTools.findGokt("", checkout, ctx()).path)
    }

    @Test
    fun `gokt - a wrong setting is an error that names the setting, not a silent fallback`() {
        exe(home.resolve(".local/bin"), "gokt")
        val r = GoktTools.findGokt(root.resolve("nope").toString(), null, ctx())
        assertNull(r.path)
        assertTrue(r.message().contains("not an executable file"))
    }

    @Test
    fun `a missing tool names the tool, the places searched and the fix`() {
        val r = GoktTools.findGokt("", root.resolve("p"), ctx(root.resolve("pathbin").toString()))
        assertFalse(r.found)
        val m = r.message()
        assertTrue(m, m.startsWith("gokt was not found"))
        assertTrue(m, m.contains("PATH") && m.contains(home.resolve(".local/bin").toString()))
        assertTrue(m, m.contains("install.sh"))
        assertTrue(GoktTools.findGo("", ctx()).message().contains("https://go.dev/dl/"))
        assertTrue(GoktTools.findDlv("", null, ctx()).message().contains("go install github.com/go-delve/delve/cmd/dlv@latest"))
    }

    // ---- go ---------------------------------------------------------------------------------------------------------------------------------

    @Test
    fun `go - setting, PATH, GOROOT, system dirs`() {
        val set = exe(root.resolve("mine"), "go")
        val onPath = exe(root.resolve("pathbin"), "go")
        val goroot = exe(root.resolve("goroot/bin"), "go")
        val system = exe(sys, "go")
        assertEquals(set, GoktTools.findGo(set, ctx(root.resolve("pathbin").toString())).path)
        assertEquals(onPath, GoktTools.findGo("", ctx(root.resolve("pathbin").toString())).path)
        assertEquals(goroot, GoktTools.findGo("", ctx(env = mapOf("GOROOT" to root.resolve("goroot").toString()))).path)
        assertEquals(system, GoktTools.findGo("", ctx()).path)
    }

    @Test
    fun `go - sdk, mise and asdf installs take the newest version by number`() {
        assertNull(GoktTools.findGo("", ctx()).path)
        val asdf = exe(home.resolve(".asdf/installs/golang/1.9.0/go/bin"), "go")
        assertEquals(asdf, GoktTools.findGo("", ctx()).path)
        exe(home.resolve(".asdf/installs/golang/1.10.2/go/bin"), "go").let { newer -> assertEquals(newer, GoktTools.findGo("", ctx()).path) }
        exe(home.resolve(".local/share/mise/installs/go/1.25.1/bin"), "go")
        val mise = exe(home.resolve(".local/share/mise/installs/go/1.26.0/bin"), "go")
        assertEquals(mise, GoktTools.findGo("", ctx()).path)
        exe(home.resolve("sdk/go1.9/bin"), "go")
        val sdk = exe(home.resolve("sdk/go1.10/bin"), "go")
        assertEquals(sdk, GoktTools.findGo("", ctx()).path)
    }

    // ---- dlv --------------------------------------------------------------------------------------------------------------------------------

    @Test
    fun `dlv - setting, PATH, GOBIN, go env GOPATH, home go bin, mise`() {
        val mise = exe(home.resolve(".local/share/mise/installs/dlv/1.26.0/bin"), "dlv")
        val go = exe(root.resolve("goinst"), "go")
        assertEquals(mise, GoktTools.findDlv("", go, ctx()).path)
        val homeGo = exe(home.resolve("go/bin"), "dlv")
        assertEquals(homeGo, GoktTools.findDlv("", go, ctx()).path)
        val gopath = exe(root.resolve("gp/bin"), "dlv")
        assertEquals(gopath, GoktTools.findDlv("", go, ctx(gopath = root.resolve("gp").toString())).path)
        val gobin = exe(root.resolve("gobin"), "dlv")
        assertEquals(gobin, GoktTools.findDlv("", go, ctx(env = mapOf("GOBIN" to root.resolve("gobin").toString()), gopath = root.resolve("gp").toString())).path)
        val onPath = exe(root.resolve("pathbin"), "dlv")
        assertEquals(onPath, GoktTools.findDlv("", go, ctx(root.resolve("pathbin").toString(), mapOf("GOBIN" to root.resolve("gobin").toString()))).path)
        val set = exe(root.resolve("mine"), "dlv")
        assertEquals(set, GoktTools.findDlv(set, go, ctx(root.resolve("pathbin").toString())).path)
    }

    @Test
    fun `dlv - go env GOPATH is only asked when PATH and GOBIN had nothing`() {
        val go = exe(root.resolve("goinst"), "go")
        exe(root.resolve("pathbin"), "dlv")
        val c = ToolContext(root.resolve("pathbin").toString(), emptyMap(), home, false, emptyList(), { error("go env must not run") })
        assertTrue(GoktTools.findDlv("", go, c).found)
    }

    @Test
    fun `resolve - dlv is only required for Debug`() {
        exe(root.resolve("pathbin"), "gokt")
        exe(root.resolve("pathbin"), "go")
        val c = ctx(root.resolve("pathbin").toString())
        assertTrue(GoktTools.resolve("", "", "", null, debug = false, ctx = c).ok)
        val dbg = GoktTools.resolve("", "", "", null, debug = true, ctx = c)
        assertFalse(dbg.ok)
        assertEquals(listOf("dlv"), dbg.missing.map { it.tool })
    }

    @Test
    fun `version names compare by number`() {
        assertTrue(GoktTools.compareVersions("1.10", "1.9") > 0)
        assertTrue(GoktTools.compareVersions("1.26.0", "1.26") > 0)
        assertEquals(0, GoktTools.compareVersions("1.2", "1.2"))
    }

    // ---- launch -----------------------------------------------------------------------------------------------------------------------------

    @Test
    fun `the launch runs the resolved gokt with the go and dlv directories in front of PATH`() {
        val gokt = exe(home.resolve(".local/bin"), "gokt")
        val go = exe(sys, "go")
        val dlv = exe(home.resolve("go/bin"), "dlv")
        val line = GoktLaunch.commandLine(gokt, "/proj", debug = true, programArguments = "a b", go = go, dlv = dlv, parentPath = "/usr/bin${File.pathSeparator}/bin")
        assertEquals(gokt, line.exePath)
        assertEquals(listOf("debug", "--listen", "127.0.0.1:0", "--", "a", "b"), line.parametersList.list)
        assertEquals(listOf(sys.toString(), home.resolve("go/bin").toString(), "/usr/bin", "/bin"), line.environment["PATH"]!!.split(File.pathSeparator))
        assertFalse("native gokt finds its own JDK", line.environment.containsKey("JAVA_HOME"))
    }

    @Test
    fun `run without dlv puts only the go directory in front`() {
        val go = exe(sys, "go")
        val line = GoktLaunch.commandLine("/x/gokt", "/proj", debug = false, programArguments = "", go = go, parentPath = "/bin")
        assertEquals(listOf("run"), line.parametersList.list)
        assertEquals(listOf(sys.toString(), "/bin"), line.environment["PATH"]!!.split(File.pathSeparator))
    }
}
