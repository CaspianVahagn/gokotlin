package gokotlin.tests

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/** P-44: the JDK-less step of the consumer test is real: it removes java from PATH and fails when one is still reachable. */
class JdkFreeTest {
    private fun tool(dir: Path, name: String) { Files.createDirectories(dir); Files.writeString(dir.resolve(name), "#!/bin/sh\n"); dir.resolve(name).toFile().setExecutable(true) }

    @Test
    fun `a java on PATH is reachable`(@TempDir tmp: Path) {
        tool(tmp.resolve("jdk/bin"), "java")
        tool(tmp.resolve("go/bin"), "go")
        val path = listOf(tmp.resolve("go/bin"), tmp.resolve("jdk/bin")).joinToString(File.pathSeparator)
        assertEquals(tmp.resolve("jdk/bin/java").toString(), JdkFree.reachable(path))
        assertNull(JdkFree.reachable(tmp.resolve("go/bin").toString()))
    }

    @Test
    fun `withoutJava drops a JDK directory, keeps the Go directory and links the other tools of a mixed directory`(@TempDir tmp: Path, @TempDir scratch: Path) {
        tool(tmp.resolve("jdk/bin"), "java"); tool(tmp.resolve("jdk/bin"), "javac")
        tool(tmp.resolve("go/bin"), "go")
        tool(tmp.resolve("usr/bin"), "java"); tool(tmp.resolve("usr/bin"), "gcc"); tool(tmp.resolve("usr/bin"), "ls")
        val path = listOf("jdk/bin", "go/bin", "usr/bin").joinToString(File.pathSeparator) { tmp.resolve(it).toString() }
        val clean = JdkFree.withoutJava(path, scratch)
        assertNull(JdkFree.reachable(clean), clean)
        val dirs = clean.split(File.pathSeparator)
        assertEquals(2, dirs.size, clean)
        assertEquals(tmp.resolve("go/bin").toString(), dirs[0])
        assertTrue(Files.exists(Path.of(dirs[1], "gcc")) && Files.exists(Path.of(dirs[1], "ls")), clean)
        assertFalse(Files.exists(Path.of(dirs[1], "java")), clean)
        assertNotNull(JdkFree.reachable(path))
    }
}
