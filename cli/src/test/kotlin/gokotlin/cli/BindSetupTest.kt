package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

class BindSetupTest {
    private val quiet = PrintStream(ByteArrayOutputStream())

    @Test
    fun `the checkout's bind is found from the install directory`(@TempDir repo: Path) {
        Files.createDirectories(repo.resolve("bind")); Files.writeString(repo.resolve("bind/go.mod"), "module x\n")
        val lib = Files.createDirectories(repo.resolve("cli/build/install/gokt/lib"))
        assertEquals(repo.resolve("bind"), BindSetup.checkoutBind(lib))
    }

    @Test
    fun `an unpacked release zip is not a checkout`(@TempDir dir: Path) {
        val lib = Files.createDirectories(dir.resolve("a/b/c/gokt-v1/lib"))
        Files.createDirectories(dir.resolve("bind")); Files.writeString(dir.resolve("bind/go.mod"), "module x\n")
        assertNull(BindSetup.checkoutBind(lib))
        assertNull(BindSetup.checkoutBind(null))
    }

    @Test
    fun `the caller's choice wins and commands without binding are left alone`(@TempDir repo: Path) {
        Files.createDirectories(repo.resolve("bind")); Files.writeString(repo.resolve("bind/go.mod"), "module x\n")
        val lib = Files.createDirectories(repo.resolve("cli/build/install/gokt/lib"))
        val given = mapOf("GOKT_BIND" to "/x/bind")
        assertEquals(given, BindSetup.environment(listOf("run"), given, quiet, lib))
        assertEquals(emptyMap<String, String>(), BindSetup.environment(listOf("init", "demo"), emptyMap(), quiet, lib))
        assertEquals(emptyMap<String, String>(), BindSetup.environment(listOf("--version"), emptyMap(), quiet, lib))
    }
}
