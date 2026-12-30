import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import go.path.filepath.join

/** P-254: the parts of `gokt serve` that need no JVM (the daemon itself is tested by the cli's `ServeTest` and the plugin's TestKit tests). */
class ServeTest : TempDirTest() {
    private fun env(vararg pairs: Pair<String, String>): (String) -> String {
        val m = mutableMapOf<String, String>()
        for (p in pairs) m[p.first] = p.second
        return { m[it] ?: "" }
    }

    @Test
    fun `the identity of a toolchain is the names and sizes of its jars, not their place or order`() {
        val a = tempDir()
        val b = tempDir()
        writeText(join(a, "x-1.jar"), "abc")
        writeText(join(a, "y.jar"), "hello")
        writeText(join(b, "y.jar"), "hello")
        writeText(join(b, "x-1.jar"), "abc")
        val sep = pathListSeparator()
        val first = serveIdentity(join(a, "x-1.jar") + sep + join(a, "y.jar"))
        // the value of the JVM side for the same files (cli ServeTest: ServeMain.identity)
        assertEquals("8e7e256fe302d807", first)
        assertEquals(first, serveIdentity(join(b, "y.jar") + sep + join(b, "x-1.jar") + sep + join(b, "missing.jar")), "another place, another order, a missing entry")
        writeText(join(b, "y.jar"), "hello!")
        assertNotEquals(first, serveIdentity(join(b, "y.jar") + sep + join(b, "x-1.jar")), "a jar of another size is another toolchain")
        writeText(join(b, "z.jar"), "")
        assertNotEquals(first, serveIdentity(join(a, "x-1.jar") + sep + join(a, "y.jar") + sep + join(b, "z.jar")), "one jar more is another toolchain")
    }

    @Test
    fun `GOKT_SERVE=off turns the daemon off, anything else leaves it on`() {
        assertNull(serveDisabled(env()))
        assertNull(serveDisabled(env("GOKT_SERVE" to "on")))
        assertEquals("GOKT_SERVE=off", serveDisabled(env("GOKT_SERVE" to " OFF ")))
        assertEquals("GOKT_SERVE=0", serveDisabled(env("GOKT_SERVE" to "0")))
        assertEquals("GOKT_SERVE=false", serveDisabled(env("GOKT_SERVE" to "false")))
    }

    @Test
    fun `the daemon runs with G1 and its own heap limit, then the start-up cache`() {
        assertEquals(listOf("-Xmx2g", "-XX:MaxMetaspaceSize=512m"), serveOptions(DEFAULT_SERVE_HEAP))
        assertTrue(serveOptions("1g").none { it.contains("ParallelGC") }, "G1 gives memory back while the daemon idles")
    }

    @Test
    fun `the status line says what the daemon holds`() {
        val st = mapOf(
            "pid" to "4711", "version" to "v1.2.3", "started" to "0", "builds" to "3", "restartAfter" to "200", "active" to "0", "idle" to "65000", "idleLimit" to "600000",
            "heapUsed" to "104857600", "heapCommitted" to "209715200", "heapMax" to "2147483648", "rss" to "734003200",
        )
        val line = statusLine("abc", st)
        assertTrue(line.startsWith("gokt: compiler daemon 4711 (gokt v1.2.3, toolchain abc): up "), line)
        assertTrue(line.endsWith(", 3 builds (fresh one after 200), idle 1 min of 10 min, heap 100 MB used of 200 MB committed (limit 2048 MB), resident 700 MB"), line)
        assertTrue(statusLine("abc", st + ("active" to "2")).contains("compiling (2 queued or running)"))
    }
}
