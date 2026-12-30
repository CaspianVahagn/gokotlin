import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import go.path.filepath.join

/** P-250: the start-up cache options of a delegated command (the same rules as `CompilerJvm` of the JVM side, `AotCacheTest` of the cli checks the same values there). */
class AotTest : TempDirTest() {
    private fun env(vararg pairs: Pair<String, String>): (String) -> String {
        val m = mutableMapOf<String, String>()
        for (p in pairs) m[p.first] = p.second
        return { m[it] ?: "" }
    }

    @Test
    fun `the cache key is the SHA-256 of the java command and the class path, as on the JVM side`() {
        assertEquals("5af5b913380b1b1b", aotKey("/jdk/bin/java", "/a.jar:/b.jar"))
        val home = tempDir()
        assertEquals(join(home, "aot", "gokt-5af5b913380b1b1b.aot"), aotFile(testSettings(home), "/jdk/bin/java", "/a.jar:/b.jar"))
    }

    @Test
    fun `a missing cache is named but not passed, an existing one is passed with its messages off`() {
        val home = tempDir()
        val s = testSettings(home)
        val file = aotFile(s, "/jdk/bin/java", "/a.jar")
        assertEquals(ONE_SHOT_OPTIONS + listOf("-Dgokt.aot.cache=$file"), compilerOptions(s, "/jdk/bin/java", "/a.jar", env()))
        writeText(file, "not really a cache: the JVM refuses it and runs without one")
        assertEquals(
            ONE_SHOT_OPTIONS + listOf("-Dgokt.aot.cache=$file", "-XX:AOTCache=$file", "-Xlog:aot*=off,cds*=off", "-Dgokt.aot.used=true"),
            compilerOptions(s, "/jdk/bin/java", "/a.jar", env()),
        )
        assertEquals(ONE_SHOT_OPTIONS, compilerOptions(testSettings(tempDir()), "/other/java", "/a.jar", env("GOKT_AOT" to "off")))
    }

    @Test
    fun `GOKT_AOT=off and options the JVM cannot combine with a cache turn it off`() {
        assertNull(aotDisabled(env()))
        assertNull(aotDisabled(env("GOKT_AOT" to "on", "JAVA_TOOL_OPTIONS" to "-Xmx1g")))
        assertEquals("GOKT_AOT=off", aotDisabled(env("GOKT_AOT" to "OFF")))
        assertEquals("GOKT_AOT=0", aotDisabled(env("GOKT_AOT" to "0")))
        // the JVM does not start with -XX:AOTCache and -Xshare:off (checked on JDK 25.0.5)
        assertEquals("JAVA_TOOL_OPTIONS contains -Xshare", aotDisabled(env("JAVA_TOOL_OPTIONS" to "-Xshare:off")))
        assertEquals("JDK_JAVA_OPTIONS contains AOTCache", aotDisabled(env("JDK_JAVA_OPTIONS" to "-XX:AOTCache=/mine.aot")))
        assertTrue(aotArgs("/x.aot", env("GOKT_AOT" to "false")).isEmpty())
        assertEquals("GOKT_JVM_OPTS contains AOTMode", aotDisabled(env("GOKT_JVM_OPTS" to "-XX:AOTMode=off")))
    }

    @Test
    fun `GOKT_JVM_OPTS come after the options of gokotlin, so a heap limit there wins`() {
        val s = testSettings(tempDir())
        val opts = compilerOptions(s, "/jdk/bin/java", "/a.jar", env("GOKT_JVM_OPTS" to "  -Xmx6g   -Dx=1 ", "GOKT_AOT" to "off"))
        assertEquals(ONE_SHOT_OPTIONS + listOf("-Xmx6g", "-Dx=1"), opts)
    }

    @Test
    fun `the options are the ones of the JVM side`() {
        // CompilerJvm.ONE_SHOT, AotTrainer.SELF_FLAGS (AotCacheTest of the cli asserts the same lists)
        assertEquals(listOf("-XX:+UseParallelGC", "-Xmx1536m", "-XX:MaxMetaspaceSize=512m"), ONE_SHOT_OPTIONS)
        assertEquals(listOf("-Xmx64m", "-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC"), AOT_TRAINER_OPTIONS)
    }
}
