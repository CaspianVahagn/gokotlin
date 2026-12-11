import go.path.filepath.join
import go.strings.Builder
import gokotlin.tui.Stream
import gokotlin.tui.Tui
import gokotlin.tui.UiFlags
import gokotlin.tui.uiMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** P-102c: the task list (the JSON of the plugin task `goktTasks`, the text of `gradlew tasks --all`), its cache, the palette entries and the plain `gokt tasks` text. */
class TasksTest {
    /** What `./gradlew -q goktTasks` prints, with a custom task of the build script (and an escape in its description), among Gradle's own lines. */
    private val json = "> Configure project :\n[{\"name\":\"build\",\"group\":\"build\",\"description\":\"Assembles and tests this project.\"}," +
        "{\"name\":\"deployDocs\",\"group\":\"publishing\",\"description\":\"Publishes the \\\"docs\\\"\\nto the site\"}," +
        "{\"name\":\"goktBuild\",\"group\":\"gokotlin\",\"description\":\"Compiles the Kotlin sources to Go below gen/ (gokt build)\"}," +
        "{\"name\":\"goktSync\",\"group\":\"gokotlin\",\"description\":\"Brings the project up to date\"}," +
        "{\"name\":\"undocumented\",\"group\":\"other\",\"description\":\"\"}]\n"

    private val text = listOf(
        "> Task :tasks", "",
        "------------------------------------------------------------", "Tasks runnable from root project 'demo'", "------------------------------------------------------------", "",
        "Build tasks", "-----------", "build - Assembles and tests this project.", "",
        "Gokotlin tasks", "--------------", "goktBuild - Compiles the Kotlin sources to Go below gen/ (gokt build)", "goktSync - Brings the project up to date", "",
        "Publishing tasks", "----------------", "deployDocs - Publishes the docs", "",
        "Other tasks", "-----------", "undocumented", "",
        "To see all tasks and more detail, run gradlew tasks --all",
    ).joinToString("\n") + "\n"

    @Test
    fun `the JSON of goktTasks gives every task with group and description, custom ones and escapes included`() {
        val tasks = parseTaskJson(json)!!
        assertEquals(listOf("build", "deployDocs", "goktBuild", "goktSync", "undocumented"), tasks.map { it.name })
        val custom = tasks.first { it.name == "deployDocs" }
        assertEquals("publishing", custom.group)
        assertEquals("Publishes the \"docs\"\nto the site", custom.description)
        assertEquals("gokotlin", tasks.first { it.name == "goktSync" }.group)
        assertEquals("", tasks.first { it.name == "undocumented" }.description)
        assertNull(parseTaskJson("no json here\n"))
        // the writer and the reader agree
        assertEquals(tasks.map { it.name + "|" + it.group + "|" + it.description }, parseTaskJson(taskJson(tasks))!!.map { it.name + "|" + it.group + "|" + it.description })
    }

    @Test
    fun `the text of gradlew tasks --all is the fallback, with the groups of the headings`() {
        val tasks = parseTasksText(text)
        assertEquals(listOf("build", "goktBuild", "goktSync", "deployDocs", "undocumented"), tasks.map { it.name })
        assertEquals("gokotlin", tasks.first { it.name == "goktSync" }.group)
        assertEquals("publishing", tasks.first { it.name == "deployDocs" }.group)
        assertEquals("other", tasks.first { it.name == "undocumented" }.group)
        assertEquals("Publishes the docs", tasks.first { it.name == "deployDocs" }.description)
        assertFalse(tasks.any { it.name.startsWith("To") || it.name.startsWith(">") || it.name.startsWith("-") })
    }

    private fun project(withWrapper: Boolean = true): String {
        val dir = tempDir()
        writeText(join(dir, "go.mod"), "module example.com/x\n")
        writeText(join(dir, "build.gradle.kts"), "// build\n")
        if (withWrapper) writeText(join(dir, "gradlew"), "#!/bin/sh\n")
        return dir
    }

    @Test
    fun `fetching asks the plugin task first and caches the answer for the same build files`() {
        val dir = project()
        val asked = ArrayList<String>()
        val gradle = { args: List<String> ->
            asked.add(args.joinToString(" "))
            json
        }
        assertNull(cachedTasks(dir))
        val list = fetchTasks(dir, gradle = gradle)
        assertEquals("goktTasks", list.source)
        assertEquals(listOf("-q --console=plain goktTasks"), asked)
        val cached = cachedTasks(dir)!!
        assertEquals("cache", cached.source)
        assertEquals(list.tasks.map { it.name }, cached.tasks.map { it.name })
        // a changed build file invalidates the cache
        writeText(join(dir, "build.gradle.kts"), "// build, changed and longer\n")
        assertNull(cachedTasks(dir))
    }

    @Test
    fun `a build whose plugin has no goktTasks is read from tasks --all`() {
        val dir = project()
        val asked = ArrayList<String>()
        val gradle = { args: List<String> ->
            asked.add(args.joinToString(" "))
            if (args.contains("goktTasks")) null else text
        }
        val list = fetchTasks(dir, gradle = gradle)
        assertEquals("gradlew tasks --all", list.source)
        assertEquals(listOf("-q --console=plain goktTasks", "-q --console=plain tasks --all"), asked)
        assertTrue(list.tasks.any { it.name == "deployDocs" })
        // Gradle that fails: nothing is cached
        val dir2 = project()
        assertEquals("gradlew failed", fetchTasks(dir2) { _ -> null }.source)
        assertNull(cachedTasks(dir2))
    }

    @Test
    fun `a project without a wrapper has no Gradle tasks`() {
        val list = cachedTasks(project(withWrapper = false))!!
        assertEquals(emptyList(), list.tasks)
    }

    @Test
    fun `the palette lists the commands and then the tasks by group, the plugin group first, other last`() {
        val entries = entriesOf(CommandTable.commands, parseTaskJson(json)!!)
        val names = entries.map { it.name }
        assertEquals(CommandTable.commands.map { it.name }, names.take(CommandTable.commands.size))
        val tail = entries.drop(CommandTable.commands.size)
        assertEquals(listOf("goktBuild", "goktSync", "build", "deployDocs", "undocumented"), tail.map { it.name })
        assertTrue(tail.all { it.gradle })
        assertTrue(entries.take(CommandTable.commands.size).none { it.gradle })
        assertEquals("gokt commands", entries.first().group)
        val width = entries.maxOf { it.name.length }
        assertTrue(paletteLabel(tail.first(), width).startsWith("goktBuild"), paletteLabel(tail.first(), width))
        // a long description is cut for the line (`gokt help <name>` has all of it)
        assertTrue(paletteLabel(tail.first(), width).endsWith("...") && paletteLabel(tail.first(), width).length <= 22 + 2 + 46, paletteLabel(tail.first(), width))
        assertEquals("goktSync  Brings the project up to date", paletteLabel(tail[1], 8))
        assertEquals("undocumented", paletteLabel(tail.last(), width))
    }

    @Test
    fun `gokt tasks prints commands and tasks as plain lines and as JSON`() {
        val entries = entriesOf(CommandTable.commands.filter { it.name == "build" || it.name == "sync" }, parseTaskJson(json)!!)
        val out = tasksText(entries, "goktTasks")
        assertTrue(out.startsWith("gokt commands:\n  build "), out)
        assertTrue(out.contains("\ngokotlin tasks (./gradlew, goktTasks):\n  goktBuild "), out)
        assertTrue(out.contains("  goktBuild     Compiles the Kotlin sources"), out) // the names are padded to the widest one
        assertTrue(out.contains("publishing tasks (./gradlew, goktTasks):\n  deployDocs    Publishes the \"docs\"\n"), out) // the first line of a description only
        assertTrue(out.contains("  undocumented\n"), out)
        val js = tasksJson(entries)
        val back = parseTaskJson(js)!!
        assertTrue(back.any { it.name == "deployDocs" && it.group == "publishing" })
        assertTrue(js.contains("\"kind\":\"command\"") && js.contains("\"kind\":\"gradle\""), js)
    }

    @Test
    fun `commands that need something after them ask for arguments in the palette`() {
        assertTrue(asksForArguments(CommandTable.find("export")!!))
        assertTrue(asksForArguments(CommandTable.find("run")!!))
        assertTrue(asksForArguments(CommandTable.find("init")!!))
        assertFalse(asksForArguments(CommandTable.find("build")!!))
        assertFalse(asksForArguments(CommandTable.find("doctor")!!))
    }

    @Test
    fun `help of a task names its group and how to run it`() {
        val t = parseTaskJson(json)!!.first { it.name == "deployDocs" }
        val h = taskHelp(t)
        assertTrue(h.contains("task deployDocs (Gradle, group publishing)") && h.contains("run:  gokt deployDocs   or   ./gradlew deployDocs"), h)
    }

    @Test
    fun `the palette select takes the first entry when nobody answers and paints nothing in plain mode`() {
        val out = Builder()
        val pipe = Stream(false)
        val tui = Tui(uiMode(emptyMap(), pipe, pipe, UiFlags()), emptyMap(), null, out)
        val entries = entriesOf(CommandTable.commands, parseTaskJson(json)!!)
        val picked = pickEntry(tui, entries)
        assertNotNull(picked)
        assertEquals("init", picked!!.name)
        assertEquals("plain", tui.paint(gokotlin.tui.Role.ERROR, "plain"))
    }
}
