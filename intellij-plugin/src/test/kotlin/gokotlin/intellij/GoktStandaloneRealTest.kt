package gokotlin.intellij

import com.intellij.openapi.editor.impl.DocumentMarkupModel
import com.intellij.execution.actions.ConfigurationContext
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.externalSystem.model.task.ExternalSystemTaskId
import com.intellij.openapi.externalSystem.model.task.ExternalSystemTaskNotificationListener
import com.intellij.openapi.externalSystem.service.notification.ExternalSystemProgressNotificationManager
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ex.ProjectManagerEx
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiManager
import com.intellij.testFramework.PlatformTestUtil
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CopyOnWriteArrayList

/**
 * P-683 end to end: the plugin sets a gokotlin directory up with the `gokt` of this repository (`./gradlew :cli:installDist` and the native `gokt` it builds; without them the test
 * does nothing) and the IDE analyses its files. With `GOKT_STANDALONE_PROJECT=<dir>` in the environment also a copy of the project there, whose `.genki/` needs the genki library from
 * the Go module cache; the times are printed.
 */
class GoktStandaloneRealTest : GoktAnalysisTestCase() {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val native = repo.resolve("build/gokt-native/gokt")

    override fun setUp() {
        super.setUp()
        GoktStandaloneStartup.inTests = true
        GoktDirectoryChoices.getInstance().loadState(GoktDirectoryChoices.State())
        GoktWorkDirectory.parent().toFile().deleteRecursively()
        GoktSyncMemory.availableNow = { null }
        // a checkout is no release: its gokt has to be told where the compiler and gokt-bind are
        val gokt = Files.writeString(
            createTempDirectory().toPath().resolve("gokt"),
            "#!/bin/sh\nGOKT_JVM_HOME='${repo.resolve("cli/build/install/gokt")}' GOKT_BIND_DIR='${repo.resolve("bind")}' exec '$native' \"\$@\"\n",
        )
        Files.setPosixFilePermissions(gokt, PosixFilePermissions.fromString("rwxr-xr-x"))
        GoktSettings.getInstance().goktPath = gokt.toString()
    }

    override fun tearDown() {
        try {
            GoktStandaloneStartup.inTests = false
            GoktSettings.getInstance().goktPath = ""
            GoktSyncMemory.availableNow = GoktSyncMemory::available
            GoktDirectoryChoices.getInstance().loadState(GoktDirectoryChoices.State())
            GoktWorkDirectory.parent().toFile().deleteRecursively()
        } finally {
            super.tearDown()
        }
    }

    private fun tree(dir: Path) = dir.toFile().walkTopDown().onEnter { it.name != ".idea" }.filter { it.isFile }.associate { it.path to it.readText() + it.lastModified() }

    private fun time(what: String, action: () -> Unit) {
        val start = System.nanoTime()
        action()
        println("P-683 $what: ${(System.nanoTime() - start) / 1_000_000} ms, heap ${Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) shr 20 }} MB")
    }

    private fun until(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 120_000
        while (!condition()) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
            check(System.currentTimeMillis() < deadline) { "not reached: $what" }
            Thread.sleep(10)
        }
    }

    /** No sync or `gokt bind` of the project is in flight. */
    private fun idle(p: Project): Boolean = GoktSyncRunner.acquire(p).also { if (it) GoktSyncRunner.release(p) }

    private fun open(outer: Path): Project {
        val p = PlatformTestUtil.loadAndOpenProject(outer, testRootDisposable)
        until("the module") { ModuleManager.getInstance(p).modules.any { it.name.startsWith("gokt-") } }
        return p
    }

    fun testASmallProject() {
        if (!Files.isExecutable(native)) return
        val outer = createTempDirectory().toPath().toRealPath()
        val dir = outer.resolve(".genki")
        write(dir.resolve("gokt.yaml"), "source: src/main/kotlin\n")
        write(dir.resolve("go.mod"), "module example.com/genki\n\ngo 1.26\n")
        val main = write(
            dir.resolve("src/main/kotlin/Main.kt"),
            "import go.os.getgid\n\ninternal fun twice(n: Int): Int = n * 2\n\nfun main() {\n    println(twice(getgid()))\n    val wrong: Int = \"text\"\n    val jdk: java.lang.String? = null\n}\n",
        )
        val fixture = write(dir.resolve("src/testFixtures/kotlin/Fix.kt"), "fun fixture(): Int = twice(1)\n")
        val test = write(
            dir.resolve("src/test/kotlin/MainTest.kt"),
            "import go.strings.toUpper\nimport kotlin.test.Test\nimport kotlin.test.assertEquals\n\nclass MainTest {\n    @Test fun t() {\n        assertEquals(2, fixture())\n        assertEquals(\"A\", toUpper(\"a\"))\n        twice(3)\n    }\n}\n",
        )
        val before = tree(outer)
        GoktDirectoryChoices.getInstance()[dir] = true
        val p = open(outer)
        val out = GoktWorkDirectory.of(dir).out
        assertEquals(listOf("[INITIALIZER_TYPE_MISMATCH]", "[UNRESOLVED_REFERENCE]"), errors(p, main))
        assertEquals(setOf(out.resolve("stdlib/kotlin/Io.kt")), targets(p, main, "println"))
        assertEquals(setOf(out.resolve("bindings/go/os.kt")), targets(p, main, "getgid"))
        assertEmpty("fixtures see the internal declarations of the sources", errors(p, fixture))
        assertEmpty("tests see sources, fixtures, kotlin.test and the packages that only they import", errors(p, test))
        assertEquals(setOf(main), targets(p, test, "twice"))
        assertEquals(before, tree(outer))
    }

    /** P-684, the fourth criterion of P-465: a new `import go.*` resolves after saving, with no step of the user and no Gradle. */
    fun testANewGoImportResolvesAfterSaving() {
        if (!Files.isExecutable(native)) return
        val outer = createTempDirectory().toPath().toRealPath()
        val dir = outer.resolve(".genki")
        write(dir.resolve("gokt.yaml"), "source: src/main/kotlin\n")
        write(dir.resolve("go.mod"), "module example.com/genki\n\ngo 1.26\n")
        val main = write(dir.resolve("src/main/kotlin/Main.kt"), "fun main() {\n    println(toUpper(\"a\"))\n}\n")
        val tasks = CopyOnWriteArrayList<String>()
        ExternalSystemProgressNotificationManager.getInstance().addNotificationListener(object : ExternalSystemTaskNotificationListener {
            override fun onStart(projectPath: String, id: ExternalSystemTaskId) { tasks += projectPath }
        }, testRootDisposable)
        GoktDirectoryChoices.getInstance()[dir] = true
        val p = open(outer)
        val out = GoktWorkDirectory.of(dir).out
        until("the first run") { Files.isRegularFile(out.resolve("sources.txt")) }
        assertEquals(listOf("[UNRESOLVED_REFERENCE]"), errors(p, main))
        val document = FileDocumentManager.getInstance().getDocument(vf(main))!!
        WriteCommandAction.runWriteCommandAction(p) { document.insertString(0, "import go.strings.toUpper\n\n") }
        val before = tree(outer)
        time("save to resolved") {
            FileDocumentManager.getInstance().saveDocument(document)
            // no highlighting while the run writes: the test daemon does not come out of a dumb mode that begins while it waits
            until("the end of the run") { Files.isRegularFile(out.resolve("bindings/go/strings.kt")) && idle(p) }
            assertEmpty(errors(p, main))
        }
        assertEquals(setOf(out.resolve("bindings/go/strings.kt")), targets(p, main, "toUpper"))
        val changed = tree(outer).filter { it.value != before[it.key] }.keys + (before.keys - tree(outer).keys)
        assertEquals("the save is the only change in the project", setOf(main.toString()), changed)
        assertEmpty("no Gradle and no other external task", tasks)
    }

    /** The Run icons in the gutter, whoever puts them there, and the run configurations that the context menu offers. */
    private fun runOffers(p: Project, path: Path): Pair<List<String>, List<String>> {
        assertEmpty(errors(p, path))
        val psi = PsiManager.getInstance(p).findFile(vf(path))!!
        val document = PsiDocumentManager.getInstance(p).getDocument(psi)!!
        val icons = DocumentMarkupModel.forDocument(document, p, true).allHighlighters.mapNotNull { it.gutterIconRenderer?.tooltipText }.filter { "Run" in it }
        val context = ConfigurationContext(psi.findElementAt(psi.text.indexOf("main(") + 1)!!)
        return icons to context.createConfigurationsFromContext().orEmpty().map { it.configuration.javaClass.simpleName }
    }

    /** P-685: `.genki/` has no Run icon, the same directory opened as the project has one. */
    fun testNoRunIconInADirectoryInsideAProject() {
        if (!Files.isExecutable(native)) return
        val outer = createTempDirectory().toPath().toRealPath()
        val dir = outer.resolve(".genki")
        write(dir.resolve("gokt.yaml"), "source: src/main/kotlin\n")
        write(dir.resolve("go.mod"), "module example.com/genki\n\ngo 1.26\n")
        val main = write(dir.resolve("src/main/kotlin/Main.kt"), "fun main() {\n    println(1)\n}\n")
        GoktDirectoryChoices.getInstance()[dir] = true
        val inside = open(outer)
        // the context menu keeps the gokotlin run, asked for by the user; without it a JVM run would be offered that cannot work
        assertEquals(emptyList<String>() to listOf("GoktRunConfiguration"), runOffers(inside, main))
        ProjectManagerEx.getInstanceEx().forceCloseProject(inside)
        val alone = open(dir)
        val (icons, configurations) = runOffers(alone, main)
        assertFalse("no icon at all", icons.isEmpty())
        assertEquals(listOf("GoktRunConfiguration"), configurations)
    }

    fun testTheProjectOfTheEnvironment() {
        val given = System.getenv("GOKT_STANDALONE_PROJECT")?.let { Path.of(it) } ?: return
        val outer = createTempDirectory().toPath().toRealPath().resolve("outer")
        given.toFile().copyRecursively(outer.toFile())
        val dir = outer.resolve(".genki")
        val before = tree(outer)
        GoktDirectoryChoices.getInstance()[dir] = true
        lateinit var p: Project
        time("first setup, open to module") { p = open(outer) }
        time("indexes") { settle(p) }
        val files = dir.resolve("src/main/kotlin").toFile().walkTopDown().filter { it.extension == "kt" }.map { it.toPath() }.toList()
        for (f in files) time("highlighting of ${f.fileName}") { assertEmpty(errors(p, f)) }
        val out = GoktWorkDirectory.of(dir).out
        val library = Files.readAllLines(out.resolve("dependencies.txt")).map { Path.of(it) }
        fun all(name: String) = files.flatMapTo(HashSet()) { targets(p, it, name) }
        for (name in listOf("stage", "docker")) assertTrue("$name: ${all(name)}", all(name).any { t -> library.any { t?.startsWith(it) == true } })
        val go = files.flatMap { f -> Files.readAllLines(f) }.first { it.startsWith("import go.") }.substringAfterLast('.').trim()
        assertTrue("$go: ${all(go)}", all(go).any { it?.startsWith(out.resolve("bindings")) == true })
        val sources = Files.getLastModifiedTime(out.resolve("sources.txt"))
        assertEquals(before, tree(outer))

        ProjectManagerEx.getInstanceEx().forceCloseProject(p)
        time("unchanged reopen, open to module") { p = open(outer) }
        time("indexes") { settle(p) }
        time("highlighting of ${files.first().fileName}") { assertEmpty(errors(p, files.first())) }
        // the run behind the reopen
        val end = System.currentTimeMillis() + 20_000
        until("the end of the run") { System.currentTimeMillis() > end }
        assertEquals("an unchanged run writes nothing", sources, Files.getLastModifiedTime(out.resolve("sources.txt")))
        assertEquals(before, tree(outer))
        val broken = write(dir.resolve("src/main/kotlin/Probe.kt"), "fun probe() {\n    val n: Int = \"text\"\n    val s: java.lang.String? = null\n    println(n)\n}\n")
        assertEquals(listOf("[INITIALIZER_TYPE_MISMATCH]", "[UNRESOLVED_REFERENCE]"), errors(p, broken))
        assertEquals(setOf(out.resolve("stdlib/kotlin/Io.kt")), targets(p, broken, "println"))
    }
}
