import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CommandTableTest {
    /** The same dump as cli/src/test/.../LauncherTableTest.kt writes for the JVM CLI. */
    private fun dump(commands: List<Command>): String {
        val sb = StringBuilder()
        sb.append("=== usage\n").append(CommandTable.usage(commands))
        for (c in commands) sb.append("=== help ${c.name}\n").append(CommandTable.help(c))
        return sb.toString()
    }

    @Test
    fun `the copy of the command table renders the texts of the JVM CLI`() {
        val expected = readText(findUp("testdata/command-table.txt"))
        assertEquals(expected, dump(CommandTable.jvmCommands))
    }

    @Test
    fun `the usage of the launcher lists the JVM commands and its own`() {
        val usage = CommandTable.usage()
        for (c in CommandTable.jvmCommands) assertTrue(usage.contains("gokt ${c.name}"), usage)
        assertTrue(usage.contains("gokt doctor") && usage.contains("gokt jdk") && usage.contains("gokt setup"), usage)
        assertNotNull(CommandTable.find("stubs"), "stubs is an alias of bind")
        assertEquals("bind", CommandTable.find("stubs")!!.name)
    }

    @Test
    fun `the commands that go to the JVM are exactly the ones that are not native`() {
        val native = CommandTable.commands.filter { it.native }.map { it.name }
        assertEquals(listOf("doctor", "tasks", "sync", "jdk", "setup", "serve"), native)
    }
}
