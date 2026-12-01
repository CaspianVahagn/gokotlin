package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.name

/** T11: only `:compiler:frontend-bridge` may touch Kotlin FIR / CLI / IntelliJ internals. IR (`ir.*`) is allowed elsewhere. */
class IsolationTest {
    private val forbidden = listOf("org.jetbrains.kotlin.fir.", "org.jetbrains.kotlin.cli.", "org.jetbrains.kotlin.com.intellij.")

    @Test
    fun `no FIR, CLI or IntelliJ imports outside frontend-bridge`() {
        val compilerDir = Path.of("..").toAbsolutePath().normalize() // test working dir is compiler/driver
        assertTrue(compilerDir.name == "compiler" && Files.isDirectory(compilerDir.resolve("driver")), "unexpected cwd: $compilerDir")
        val violations = ArrayList<String>()
        Files.list(compilerDir).use { it.toList() }
            .filter { Files.isDirectory(it) && it.name != "frontend-bridge" }
            .sortedBy { it.name }
            .forEach { module ->
                val main = module.resolve("src/main")
                if (!Files.isDirectory(main)) return@forEach
                Files.walk(main).use { it.toList() }.filter { it.extension == "kt" }.sorted().forEach { f ->
                    Files.readAllLines(f).forEachIndexed { i, line ->
                        val t = line.trim()
                        if ((t.startsWith("import ") || t.startsWith("package ")) && forbidden.any { t.contains(it) }) {
                            violations += "${compilerDir.relativize(f)}:${i + 1}: $t"
                        }
                    }
                }
            }
        assertTrue(violations.isEmpty(), "internal imports outside frontend-bridge:\n" + violations.joinToString("\n"))
    }

    @Test
    fun `irDump prints the user file IR calling println from the stdlib`() {
        val hello = Path.of("../../tests/golden/hello.kt").toAbsolutePath().normalize()
        val out = StringBuilder()
        val err = StringBuilder()
        val code = irDump(listOf(hello), false, hello.parent, out, err)
        assertTrue(code == 0, err.toString())
        assertTrue("println" in out && "FUN name:main" in out, out.toString())
        assertTrue("<stdlib>" !in out, "stdlib files must not be dumped by default")
    }
}
