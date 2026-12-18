package gokotlin.cli

import gokotlin.driver.CompilerJvm
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** P-250: the `gokt-jvm` start script (`cli/build/install/gokt/bin/gokt-jvm`) starts the JVM with [CompilerJvm.ONE_SHOT] and the toolchain's start-up cache. */
class StartScriptTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val script = repo.resolve("cli/build/install/gokt/bin/gokt-jvm")

    /** A JAVA_HOME whose java prints its arguments, one per line. */
    private fun fakeJava(dir: Path): Path {
        val bin = Files.createDirectories(dir.resolve("bin"))
        val java = bin.resolve("java")
        Files.writeString(java, "#!/bin/sh\nfor a in \"\$@\"; do printf '%s\\n' \"\$a\"; done\n")
        java.toFile().setExecutable(true)
        return dir
    }

    private fun args(javaHome: Path, env: Map<String, String>): List<String> {
        val pb = ProcessBuilder("sh", script.toString(), "--version").redirectErrorStream(true)
        pb.environment().keys.removeAll(listOf("GOKT_AOT", "GOKT_HOME", "JAVA_OPTS", "GOKT_JVM_OPTS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS"))
        pb.environment()["JAVA_HOME"] = javaHome.toString()
        pb.environment().putAll(env)
        val p = pb.start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(p.waitFor(1, TimeUnit.MINUTES))
        assertEquals(0, p.exitValue(), out)
        return out.lines().filter { it.isNotEmpty() }
    }

    @Test
    fun `the script passes the one-shot options and the cache of its toolchain`(@TempDir tmp: Path) {
        assumeFalse(System.getProperty("os.name").lowercase().startsWith("windows"), "the Unix script")
        val home = tmp.resolve("gokt home with a space")
        val java = fakeJava(tmp.resolve("jdk"))
        val first = args(java, mapOf("GOKT_HOME" to home.toString()))
        assertEquals(CompilerJvm.ONE_SHOT, first.take(CompilerJvm.ONE_SHOT.size), first.toString())
        val named = first.single { it.startsWith("-D${CompilerJvm.AOT_PROPERTY}=") }.substringAfter("=")
        assertTrue(named.startsWith(home.resolve("aot").resolve("gokt-").toString()) && named.endsWith(".aot"), named)
        assertFalse(first.any { it.startsWith("-XX:AOTCache") }, "no cache yet: $first")
        assertEquals(listOf("-classpath"), first.filter { it == "-classpath" })
        assertEquals(listOf("gokotlin.cli.MainKt", "--version"), first.takeLast(2))

        Files.createDirectories(home.resolve("aot")); Files.writeString(Path.of(named), "cache")
        val second = args(java, mapOf("GOKT_HOME" to home.toString()))
        assertTrue(second.containsAll(listOf("-D${CompilerJvm.AOT_PROPERTY}=$named", "-XX:AOTCache=$named", CompilerJvm.AOT_QUIET, "-D${CompilerJvm.AOT_USED_PROPERTY}=true")), second.toString())
        // the same toolchain and Java command, the same file
        assertEquals(second, args(java, mapOf("GOKT_HOME" to home.toString())))

        for (off in listOf(mapOf("GOKT_AOT" to "off"), mapOf("JAVA_TOOL_OPTIONS" to "-Xshare:off"), mapOf("JAVA_OPTS" to "-XX:AOTCache=/mine.aot"), mapOf("JDK_JAVA_OPTIONS" to "-XX:SharedArchiveFile=/a.jsa"))) {
            val a = args(java, mapOf("GOKT_HOME" to home.toString()) + off)
            assertFalse(a.any { it.contains("gokt.aot") || it == "-XX:AOTCache=$named" }, "$off: $a")
            assertEquals(CompilerJvm.ONE_SHOT, a.take(CompilerJvm.ONE_SHOT.size))
        }
    }

    @Test
    fun `the real JVM starts with the script's options, and --version trains no cache`(@TempDir tmp: Path) {
        assumeFalse(System.getProperty("os.name").lowercase().startsWith("windows"), "the Unix script")
        val pb = ProcessBuilder("sh", script.toString(), "--version")
        pb.environment()["GOKT_HOME"] = tmp.toString()
        pb.environment()["JAVA_HOME"] = System.getProperty("java.home")
        pb.environment().remove("GOKT_AOT")
        val p = pb.start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        val err = p.errorStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(p.waitFor(1, TimeUnit.MINUTES))
        assertEquals(0, p.exitValue(), err)
        assertEquals("gokt ${BuildInfo.goVersion} (Kotlin ${BuildInfo.kotlin})\n", out)
        assertFalse(Files.exists(tmp.resolve("aot")), "--version compiles nothing: no training")
    }
}
