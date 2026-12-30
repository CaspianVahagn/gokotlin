import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** P-172: the native `gokt` at the root of a workspace (no `go.mod`): its detection, the task list of every project, the readiness of the root and a line per project. */
class WorkspaceTest : TempDirTest() {
    private val v = "v1.2.3"
    private val good = ReadinessEnv("go1.26.2", 25, v)

    /** `gokt init ws --workspace` (published, v1.2.3) + `gokt add lib core` + `gokt add app app-a --uses core`. */
    private fun workspace(): String {
        val ws = join(tempDir(), "ws")
        assertEquals(0, runInit(InitOptions(ws, "example.com/ws", null, false, null, v, false, true)))
        assertEquals(0, runAdd(parseAdd(listOf("lib", "core"))!!, ws))
        assertEquals(0, runAdd(parseAdd(listOf("app", "app-a", "--uses", "core"))!!, ws))
        return ws
    }

    private fun line(project: String, vararg names: String): String =
        names.joinToString(",", "[", "]") { "{\"name\":\"$it\",\"group\":\"gokt\",\"description\":\"$it of $project\",\"project\":\"$project\"}" }

    @Test
    fun `the root of a workspace is found from itself and from a directory that is no project, never from inside a project`() {
        val ws = workspace()
        assertEquals(listOf("app-a", "core"), includedProjects(ws))
        assertNull(findProjectRoot(ws), "the root has no go.mod")
        assertEquals(ws, findWorkspaceRoot(ws))
        assertEquals(ws, findWorkspaceRoot(join(ws, "gradle", "wrapper")))
        assertEquals(ws, findGradleDir(ws))
        // inside a project nothing changes (P-169): the project is the directory, its Gradle path names it
        for (p in listOf("app-a", "core")) {
            assertNull(findWorkspaceRoot(join(ws, p)))
            assertNull(findWorkspaceRoot(join(ws, p, "src", "main", "kotlin")))
            assertEquals(join(ws, p), findGradleDir(join(ws, p, "src")))
            assertEquals(":$p", gradlePathOf(join(ws, p)))
        }
        assertEquals(":", gradlePathOf(ws))
        assertEquals("1.2.3", versionFor(ws))
        assertTrue(declaresPlugin(ws))
    }

    @Test
    fun `include lines of any form count when the directory has a go_mod, comments and other builds do not`() {
        val root = tempDir()
        writeText(join(root, "settings.gradle.kts"), "rootProject.name = \"x\"\n// include(\"old\")\ninclude(\"a\", \":tools:gen\") // two\ninclude 'g'\nincludeBuild(\"plugin\")\ninclude(\"docs\")\n")
        for (p in listOf("a", "tools/gen", "g", "old", "plugin")) writeText(join(root, p, "go.mod"), "module x/$p\n")
        assertEquals(listOf("a", "g", "tools/gen"), includedProjects(root))
        assertEquals(":tools:gen", gradlePathOf(join(root, "tools", "gen")))
        assertEquals(root, findWorkspaceRoot(join(root, "docs")))
        // a Gradle build whose projects are no gokt projects, and has no markers, is no workspace
        val other = tempDir()
        writeText(join(other, "settings.gradle.kts"), "include(\"lib\")\n")
        writeText(join(other, "lib", "build.gradle.kts"), "\n")
        assertNull(findWorkspaceRoot(other))
        assertNull(findGradleDir(other))
        // a fresh workspace without projects is one (the markers of gokt add)
        val fresh = join(tempDir(), "fresh")
        assertEquals(0, runInit(InitOptions(fresh, "example.com/fresh", null, false, null, v, false, true)))
        assertEquals(fresh, findWorkspaceRoot(fresh))
        assertEquals(emptyList(), includedProjects(fresh))
    }

    @Test
    fun `at the root the tasks of every project are named by path, inside a project by name`() {
        val core = line(":core", "goktSync", "goktTest")
        val app = line(":app-a", "goktRun", "goktTest")
        val output = "> Task :core:goktTasks\n$core\n$app\n"
        assertEquals(listOf(":app-a:goktRun", ":app-a:goktTest", ":core:goktSync", ":core:goktTest"), parseTaskListing(output, ":")!!.map { it.name })
        assertEquals("goktRun of :app-a", parseTaskListing(output, ":")!!.first { it.name == ":app-a:goktRun" }.description)
        assertEquals(listOf("goktRun", "goktTest"), parseTaskListing(app, ":app-a")!!.map { it.name })
        // a root that is a project itself (P-170): its own tasks by name, the others by path
        assertEquals(listOf(":core:goktSync", ":core:goktTest", "goktRun"), parseTaskListing("$core\n${line(":", "goktRun")}", ":")!!.map { it.name })
        // a plugin before P-172: one line is taken as it is, several cannot be told apart
        val old = "[{\"name\":\"goktRun\",\"group\":\"gokotlin\",\"description\":\"\"}]"
        assertEquals(listOf("goktRun"), parseTaskListing(old, ":")!!.map { it.name })
        assertNull(parseTaskListing("$old\n$old", ":"))
        assertNull(parseTaskListing("no listing\n", ":"))
    }

    @Test
    fun `the task list of a workspace is cached for the build files of the root and of every project`() {
        val ws = workspace()
        val asked = ArrayList<String>()
        val list = fetchTasks(ws, gradlePathOf(ws)) { args ->
            asked.add(args.joinToString(" "))
            line(":core", "goktTest") + "\n" + line(":app-a", "goktRun") + "\n"
        }
        assertEquals(listOf("-q --console=plain goktTasks"), asked)
        assertEquals(listOf(":app-a:goktRun", ":core:goktTest"), list.tasks.map { it.name })
        assertEquals(listOf(":app-a:goktRun", ":core:goktTest"), cachedTasks(ws)!!.tasks.map { it.name })
        writeText(join(ws, "app-a", "build.gradle.kts"), readText(join(ws, "app-a", "build.gradle.kts")) + "tasks.register(\"deploy\")\n")
        assertNull(cachedTasks(ws), "a changed build file of a project invalidates the list of the root")
        // the text of tasks --all (a plugin without goktTasks) names them by path as well
        val text = "Gokotlin tasks\n--------------\napp-a:goktRun - Runs the program\ncore:goktTest - Tests\n"
        val fallback = fetchTasks(ws, ":") { args -> if (args.contains("goktTasks")) null else text }
        assertEquals(listOf(":app-a:goktRun", ":core:goktTest"), fallback.tasks.map { it.name })
        assertEquals("gradlew tasks --all", fallback.source)
    }

    @Test
    fun `a local workspace takes the plugin from the included build of the checkout, which has no version to compare`() {
        val ws = join(tempDir(), "ws")
        assertEquals(0, runInit(InitOptions(ws, "example.com/ws", null, false, findUp("rt"), v, false, true)))
        assertNull(pinnedVersion(ws))
        assertTrue(declaresPlugin(ws))
        val plugin = checkWorkspace(ws, good).first { it.what == "plugin" }
        assertEquals(Level.INFO, plugin.level, plugin.message)
        assertTrue(plugin.message.contains("/gradle-plugin (a local checkout)"), plugin.message)
    }

    @Test
    fun `the readiness of a workspace root checks its build files and summarises every project`() {
        val ws = workspace()
        val root = checkWorkspace(ws, good)
        assertEquals(listOf("go", "plugin", "gradle", "gradle.properties", "mise"), root.map { it.what })
        assertFalse(root.any { it.level == Level.ERROR || it.level == Level.WARN }, root.map { it.what + ": " + it.message }.toString())
        val projects = projectSummaries(ws, good, root)
        assertEquals(listOf("app-a", "core"), projects.map { it.what })
        // the app imports go.strings and has no stubs yet: a warning that names the project; the library imports nothing from Go: ready
        assertEquals(Level.WARN, projects[0].level, projects[0].message)
        assertEquals(Level.OK, projects[1].level, projects[1].message)
        assertEquals("ready", projects[1].message)
        writeText(join(ws, "app-a", "build", "gokt", "bindings", "go", "strings.kt"), "package x\n")
        assertEquals(listOf(Level.OK, Level.OK), projectSummaries(ws, good, root).map { it.level })
        writeText(join(ws, "core", "src", "main", "kotlin", "core", "Uses.kt"), "package core\n\nimport go.strings.toUpper\n\nfun up(s: String) = toUpper(s)\n")
        val stale = projectSummaries(ws, good, root).first { it.what == "core" }
        assertEquals(Level.WARN, stale.level)
        assertTrue(stale.message.startsWith("stubs: "), stale.message)
        assertEquals("gokt doctor in core/ shows it and fixes what is safe", stale.hint)
        // a directory without go.mod is not listed
        go.os.remove(join(ws, "app-a", "go.mod"))
        assertEquals(listOf("core"), includedProjects(ws), "a directory without go.mod is no gokt project")
        // an old plugin version in the root is the root's finding, with the fix of the root build file
        writeText(join(ws, "build.gradle.kts"), readText(join(ws, "build.gradle.kts")).replace("v1.2.3", "v1.0.0"))
        val old = checkWorkspace(ws, good).first { it.what == "plugin" }
        assertEquals(Level.WARN, old.level)
        assertNull(applyFix(ws, old.fix!!) { _, _, _ -> 0 })
        assertTrue(readText(join(ws, "build.gradle.kts")).contains("version \"v1.2.3\" apply false"))
    }
}
