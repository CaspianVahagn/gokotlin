package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * The native launcher (P-51, launcher/src/main/kotlin/CommandTable.kt) keeps a copy of [CommandTable]. This test pins the rendered texts of this table (`--help` and every
 * `<command> --help`) to launcher/testdata/command-table.txt; the launcher's own test (launcher/src/test/kotlin/CommandTableTest.kt) renders its copy, without the commands only it has
 * (`doctor`, `setup`), and compares with the same file. Change the table here and the launcher's test fails until its copy follows.
 * `UPDATE_LAUNCHER_TABLE=1 ./gradlew :cli:test --tests '*LauncherTableTest*'` rewrites the file.
 */
class LauncherTableTest {
    private val file = Path.of(System.getProperty("gokt.repoRoot")).resolve("launcher/testdata/command-table.txt")

    /** `=== usage` and one `=== help <command>` section per command, the texts exactly as `--help` prints them. */
    private fun dump(): String = buildString {
        append("=== usage\n").append(CommandTable.usage())
        for (c in CommandTable.commands) append("=== help ${c.name}\n").append(CommandTable.help(c))
    }

    @Test
    fun `the help texts of the JVM CLI are the ones the native launcher copies`() {
        if (System.getenv("UPDATE_LAUNCHER_TABLE") == "1") {
            Files.createDirectories(file.parent)
            Files.writeString(file, dump())
        }
        assertEquals(Files.readString(file), dump(), "launcher/testdata/command-table.txt is stale: UPDATE_LAUNCHER_TABLE=1 ./gradlew :cli:test --tests '*LauncherTableTest*'")
    }
}
