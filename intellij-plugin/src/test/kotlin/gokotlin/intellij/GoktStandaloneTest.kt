package gokotlin.intellij

import com.intellij.ide.trustedProjects.TrustedProjects
import com.intellij.notification.Notification
import com.intellij.notification.Notifications
import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.components.service
import com.intellij.openapi.externalSystem.ExternalSystemModulePropertyManager
import com.intellij.openapi.externalSystem.importing.ImportSpecBuilder
import com.intellij.openapi.externalSystem.model.ProjectSystemId
import com.intellij.openapi.externalSystem.model.task.ExternalSystemTaskId
import com.intellij.openapi.externalSystem.model.task.ExternalSystemTaskNotificationListener
import com.intellij.openapi.externalSystem.service.notification.ExternalSystemProgressNotificationManager
import com.intellij.openapi.externalSystem.model.project.ModuleData
import com.intellij.openapi.externalSystem.model.project.ProjectData
import com.intellij.openapi.externalSystem.service.execution.ProgressExecutionMode
import com.intellij.openapi.externalSystem.util.ExternalSystemApiUtil
import com.intellij.openapi.externalSystem.util.ExternalSystemUtil
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ex.ProjectManagerEx
import com.intellij.openapi.projectRoots.ProjectJdkTable
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiManager
import com.intellij.testFramework.HeavyPlatformTestCase
import com.intellij.testFramework.IndexingTestUtil
import com.intellij.testFramework.PlatformTestUtil
import org.jetbrains.plugins.gradle.service.project.open.createLinkSettings
import org.jetbrains.plugins.gradle.settings.DistributionType
import org.jetbrains.plugins.gradle.util.GradleConstants
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CopyOnWriteArrayList

/**
 * P-683 (ADR-0067): the plugin's way from an opened project to the module of a gokotlin directory without Gradle, with a `gokt` that is a shell script: it writes what
 * `gokt bind --out` writes and logs each start, so "no process ran" is checked. The analysis in such a module is GoktWorkspaceModuleTest and [GoktStandaloneRealTest].
 */
class GoktStandaloneTest : HeavyPlatformTestCase() {
    private val notes = CopyOnWriteArrayList<Notification>()
    private lateinit var tools: Path
    private lateinit var outer: Path

    override fun setUp() {
        super.setUp()
        System.setProperty(TRUST_DISABLED, "false")
        GoktDirectoryChoices.getInstance().loadState(GoktDirectoryChoices.State())
        GoktWorkDirectory.parent().toFile().deleteRecursively()
        GoktSyncMemory.availableNow = { null }
        tools = createTempDirectory().toPath().toRealPath()
        script("go", "exit 0")
        gokt(GOOD)
        GoktSettings.getInstance().run { goktPath = tools.resolve("gokt").toString(); goPath = tools.resolve("go").toString() }
        outer = createTempDirectory().toPath().toRealPath().resolve("outer")
        goktDir(".genki")
    }

    override fun tearDown() {
        try {
            System.clearProperty(TRUST_DISABLED)
            GoktSettings.getInstance().run { goktPath = ""; goPath = ""; runSyncAfterImport = true; runSyncOnChange = true }
            GoktSyncMemory.availableNow = GoktSyncMemory::available
            GoktDirectoryChoices.getInstance().loadState(GoktDirectoryChoices.State())
            GoktWorkDirectory.parent().toFile().deleteRecursively()
            runWriteAction {
                val table = ProjectJdkTable.getInstance()
                table.allJdks.forEach { table.removeJdk(it) } // the gokotlin SDK, and the JDK of a Gradle import
            }
        } finally {
            super.tearDown()
        }
    }

    // ---- the tools

    private fun script(name: String, body: String): Path {
        val f = Files.writeString(tools.resolve(name), "#!/bin/sh\n$body\n")
        return Files.setPosixFilePermissions(f, PosixFilePermissions.fromString("rwxr-xr-x"))
    }

    private fun gokt(body: String) = script("gokt", "printf '%s|' \"\$PWD\" \"\$@\" >> '$tools/log'; echo >> '$tools/log'\n$body")

    /** The runs so far: the working directory and the arguments. */
    private fun runs(): List<List<String>> = tools.resolve("log").let { if (Files.exists(it)) Files.readAllLines(it) else emptyList() }.map { it.removeSuffix("|").split('|') }

    // ---- the project

    private fun write(path: Path, text: String): Path { Files.createDirectories(path.parent); return Files.writeString(path, text) }

    private fun goktDir(name: String): Path {
        val dir = outer.resolve(name)
        write(dir.resolve("gokt.yaml"), "source: src/main/kotlin\n")
        write(dir.resolve("go.mod"), "module example.com/x\n\ngo 1.26\n")
        write(dir.resolve("src/main/kotlin/Main.kt"), "fun main() {}\n")
        write(dir.resolve("src/test/kotlin/MainTest.kt"), "fun t() {}\n")
        return dir
    }

    private fun open(trusted: Boolean = true): Project {
        TrustedProjects.setProjectTrusted(outer, trusted)
        val p = PlatformTestUtil.loadAndOpenProject(outer, testRootDisposable)
        p.messageBus.connect(testRootDisposable).subscribe(Notifications.TOPIC, object : Notifications {
            override fun notify(notification: Notification) { if (notification.groupId.startsWith("gokotlin")) notes += notification }
        })
        p.service<GoktStandalone>().start() // as GoktStandaloneStartup does (GoktStandaloneRealTest)
        return p
    }

    private fun vf(p: Path): VirtualFile = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(p) ?: error("no $p")

    private fun until(what: String, seconds: Int = 15, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + seconds * 1000L
        while (!condition()) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
            check(System.currentTimeMillis() < deadline) { "not reached: $what; runs ${runs()}, notes ${notes.map { it.title + ": " + it.content }}" }
            Thread.sleep(10)
        }
    }

    /** Lets everything that was started come to its end: longer than the debounce of a check and of a run. */
    private fun quiet() {
        val end = System.currentTimeMillis() + 2 * (GoktStandalone.QUIET_MS + GoktAutoSyncPlan.DEBOUNCE_MS) + 500
        until("quiet", 60) { System.currentTimeMillis() > end }
    }

    private fun ours(p: Project): List<String> = GoktWorkspaceModules.existing(p).toList()
    private fun questions() = notes.filter { it.groupId == "gokotlin setup" }
    private fun messages() = notes.filter { it.groupId == "gokotlin" }

    private fun click(n: Notification, action: String) =
        Notification.fire(n, n.actions.firstOrNull { it.templatePresentation.text == action } ?: error("no '$action' in ${n.actions.map { it.templatePresentation.text }}"), null)

    private fun setUp(p: Project, dir: String = ".genki", module: String = "gokt-genki") {
        until("the question") { questions().isNotEmpty() }
        click(questions().last(), "Set Up")
        until("the module") { module in ours(p) }
        assertTrue(p.service<GoktStandalone>().isSetUp(outer.resolve(dir)))
    }

    private fun closed(p: Project) { ProjectManagerEx.getInstanceEx().forceCloseProject(p) }

    /** Every file of the project with its bytes, without the IDE's own `.idea`. */
    private fun tree(): Map<String, String> =
        outer.toFile().walkTopDown().onEnter { it.name != ".idea" }.filter { it.isFile }.associate { it.path to it.readText() + it.lastModified() }

    // ---- the way to the module

    fun testAsksThenRunsOneBindOutsideTheProjectAndAddsTheModule() {
        val before = tree()
        val p = open()
        until("the question") { questions().isNotEmpty() }
        quiet()
        val question = questions().single()
        assertEquals("Set up gokotlin in .genki?", question.title)
        assertTrue(question.content, "runs go" in question.content && "Nothing is written into the project" in question.content)
        assertEmpty("nothing runs before the answer", runs())
        assertEmpty(ours(p))

        click(question, "Set Up")
        until("the module") { ours(p) == listOf("gokt-genki") }
        quiet()
        val dir = outer.resolve(".genki")
        val work = GoktWorkDirectory.of(dir)
        assertEquals(listOf(listOf(dir.toString(), "bind", "--out", work.out.toString())), runs())
        assertFalse(work.root.startsWith(outer))
        assertEquals(dir.toString(), Files.readString(work.root.resolve("project.txt")))
        val module = ModuleManager.getInstance(p).findModuleByName("gokt-genki")!!
        val folders = ModuleRootManager.getInstance(module).contentEntries.flatMap { it.sourceFolders.toList() }
        assertEquals(
            listOf(dir.resolve("src/main/kotlin") to false, dir.resolve("src/test/kotlin") to true, work.out.resolve("bindings") to false, work.out.resolve("stdlib") to false),
            folders.map { it.file!!.toNioPath() to it.isTestSource },
        )
        assertTrue(GoktSdk.isGoktSdk(ModuleRootManager.getInstance(module).sdk))
        assertEmpty(messages())
        assertEquals(1, questions().size)

        PlatformTestUtil.saveProject(p, true)
        assertEquals("the project has the same files", before, tree())
        val model = outer.toFile().walkTopDown().filter { it.isFile && (it.extension == "iml" || "/.idea/" in it.path) }.toList()
        assertEmpty(model.filter { f -> f.readText().let { "gokt-genki" in it || work.root.toString() in it || "GoktDirectories" in it } })
    }

    fun testAReopenAddsTheModuleAgainWithoutAQuestion() {
        val p = open()
        setUp(p)
        quiet()
        closed(p)
        gokt("exit 9") // the module comes from the work directory, whatever this run does
        val again = open()
        until("the module") { ours(again) == listOf("gokt-genki") }
        until("the run of the reopen") { runs().size == 2 }
        until("the failure") { messages().isNotEmpty() }
        assertTrue(messages().single().content, "goes on with the files of the last run" in messages().single().content)
        assertEquals(listOf("gokt-genki"), ours(again))
        assertEquals(1, questions().size)
    }

    fun testARefusalIsKept() {
        val p = open()
        until("the question") { questions().isNotEmpty() }
        click(questions().single(), "Don't Ask Again")
        quiet()
        vf(outer.resolve(".genki/go.mod")).let { VfsUtil.markDirtyAndRefresh(false, false, false, it) }
        p.service<GoktStandalone>().search(listOf(outer))
        quiet()
        closed(p)
        val again = open()
        quiet()
        assertEquals(1, questions().size)
        assertEmpty(messages())
        assertEmpty(runs())
        assertEmpty(ours(again))
        assertFalse("nothing in the project says so", outer.toFile().walkTopDown().any { it.isFile && "refused" in it.readText() })
        // the action takes it back
        again.service<GoktStandalone>().answer(listOf(outer.resolve(".genki")), true)
        until("the module") { ours(again).isNotEmpty() }
    }

    /** An answer that nobody gave: the balloon is closed or not seen. Not asked again while the project is open. */
    fun testOneQuestionPerOpenProject() {
        val p = open()
        until("the question") { questions().isNotEmpty() }
        repeat(3) { p.service<GoktStandalone>().search(listOf(outer)); quiet() }
        assertEquals(1, questions().size)
        assertEmpty(runs())
    }

    fun testAnUntrustedProjectRunsNothing() {
        GoktDirectoryChoices.getInstance()[outer.resolve(".genki")] = true // also not with an old yes
        val p = open(trusted = false)
        until("the message") { messages().isNotEmpty() }
        p.service<GoktStandalone>().search(listOf(outer))
        quiet()
        assertEquals("gokotlin is not set up in .genki", messages().single().title)
        assertEmpty(questions())
        assertEmpty(runs())
        assertEmpty(ours(p))
        TrustedProjects.setProjectTrusted(p, true)
        until("the module after the trust") { ours(p) == listOf("gokt-genki") }
        TrustedProjects.setProjectTrusted(p, false)
        until("no module without the trust") { ours(p).isEmpty() }
    }

    fun testTheQuestionComesWithTheTrust() {
        val p = open(trusted = false)
        until("the message") { messages().isNotEmpty() }
        assertEmpty(questions())
        TrustedProjects.setProjectTrusted(p, true)
        until("the question") { questions().isNotEmpty() }
        assertEmpty(runs())
    }

    // ---- failures: one message each

    private fun fails(expected: String, prepare: () -> Unit): Project {
        prepare()
        val p = open()
        until("the question") { questions().isNotEmpty() }
        click(questions().single(), "Set Up")
        until("the message") { messages().isNotEmpty() }
        repeat(2) { p.service<GoktStandalone>().search(listOf(outer)); quiet() }
        val message = messages().single()
        assertTrue(message.title + ": " + message.content, expected in message.content)
        assertEmpty(ours(p))
        return p
    }

    fun testNoGokt() {
        fails("gokt was not found") { GoktSettings.getInstance().goktPath = tools.resolve("none").toString() }
        assertEmpty(runs())
    }

    fun testNoGo() {
        fails("go was not found") { GoktSettings.getInstance().goPath = tools.resolve("none").toString() }
        assertEmpty(runs())
    }

    fun testAnOldGokt() {
        fails("too old") { gokt("echo \"gokt: unknown option '--out' for gokt bind\" >&2; exit 2") }
        assertEquals(1, runs().size)
    }

    fun testOfflineThenTryAgain() {
        val p = fails("dial tcp: &lt;b&gt;no route&lt;/b&gt;") { gokt("echo 'gokt: dial tcp: <b>no route</b>' >&2; exit 1") }
        assertEquals("one run, no loop", 1, runs().size)
        gokt(GOOD)
        click(messages().single(), "Try Again")
        until("the module") { ours(p) == listOf("gokt-genki") }
    }

    fun testTooLittleMemory() {
        val p = fails("GB of memory") { GoktSyncMemory.availableNow = { 1L shl 30 } }
        assertEmpty(runs())
        GoktSyncMemory.availableNow = { null }
        p.service<GoktStandalone>().answer(listOf(outer.resolve(".genki")), true)
        until("the module") { ours(p) == listOf("gokt-genki") }
    }

    /** A name from the repository is shown, not interpreted, and reaches the process as one argument. */
    fun testADirectoryNameIsText() {
        outer.resolve(".genki").toFile().deleteRecursively()
        val name = "<b>x<b>; touch \$HOME'"
        goktDir(name)
        val p = open()
        until("the question") { questions().isNotEmpty() }
        assertEquals("Set up gokotlin in &lt;b&gt;x&lt;b&gt;; touch \$HOME&#39;?", questions().single().title)
        click(questions().single(), "Set Up")
        until("the module") { ours(p).isNotEmpty() }
        assertEquals(outer.resolve(name).toString(), runs().single().first())
        assertEquals(4, runs().single().size)
    }

    // ---- who covers the directory

    private fun external(p: Project, dir: Path): Module {
        val module = doCreateRealModuleIn("imported", p, moduleType)
        val gradle = ProjectSystemId("GRADLE")
        ExternalSystemModulePropertyManager.getInstance(module).setExternalOptions(
            gradle, ModuleData("imported", gradle, "java", "imported", dir.toString(), dir.toString()), ProjectData(gradle, "outer", outer.toString(), outer.toString()),
        )
        ModuleRootModificationUtil.updateModel(module) { it.addContentEntry(vf(dir)) }
        return module
    }

    fun testTheModuleGoesWhenAGradleImportCoversTheDirectory() {
        val p = open()
        setUp(p)
        quiet()
        val before = runs().size
        val module = external(p, outer.resolve(".genki"))
        until("the module goes") { ours(p).isEmpty() }
        quiet()
        assertFalse(p.service<GoktStandalone>().isSetUp(outer.resolve(".genki")))
        assertEquals("gokt-genki is gone, imported stays", listOf("imported"), ModuleManager.getInstance(p).modules.map { it.name })
        assertEquals(before, runs().size)
        // the build is unlinked: the plugin takes over again
        runWriteAction { ModuleManager.getInstance(p).disposeModule(module) }
        until("the module comes back") { ours(p) == listOf("gokt-genki") }
    }

    fun testNoQuestionForAnImportedDirectory() {
        write(outer.resolve("settings.gradle.kts"), "")
        val p = open()
        quiet()
        assertEmpty("a Gradle project that is not imported yet", questions())
        external(p, outer.resolve(".genki"))
        quiet()
        assertEmpty(questions())
        assertEmpty(messages())
        assertEmpty(runs())
        // a directory that the import does not cover
        vf(outer).children
        goktDir("tools/x")
        vf(outer).refresh(false, true)
        until("the question") { questions().isNotEmpty() }
        assertEquals("Set up gokotlin in tools/x?", questions().single().title)
    }

    fun testOwnsItsFilesInAnOuterModuleAlsoWhenExcluded() {
        val p = open()
        setUp(p)
        val outerModule = doCreateRealModuleIn("outer", p, moduleType)
        ModuleRootModificationUtil.updateModel(outerModule) { it.addContentEntry(vf(outer)).addExcludeFolder(vf(outer.resolve(".genki"))) }
        quiet()
        assertEquals("the user agreed: an exclusion does not take it back", listOf("gokt-genki"), ours(p))
        assertEquals("gokt-genki", ProjectFileIndex.getInstance(p).getModuleForFile(vf(outer.resolve(".genki/src/main/kotlin/Main.kt")))?.name)
    }

    /** A real Gradle build around `.genki/` (Gradle of this build, offline: the `java` plugin needs no download). Groovy scripts: with a `.kts` script IntelliJ 2026.2 waits for ever in a modal sync, its own import of Kotlin scripts asks for a smart read there. */
    fun testARealGradleSyncAroundTheDirectory() {
        val gradle = System.getProperty("gokt.gradleHome") ?: return
        GoktSettings.getInstance().runSyncAfterImport = false // no goktSync for the directory once the build includes it
        val script = write(outer.resolve("settings.gradle"), "rootProject.name = 'outer'\n")
        write(outer.resolve("build.gradle"), "plugins { id 'java' }\n")
        write(outer.resolve("gradle.properties"), "org.gradle.jvmargs=-Xmx512m\norg.gradle.daemon.idletimeout=10000\n")
        write(outer.resolve("src/main/java/A.java"), "class A {}\n")
        val p = open()
        quiet()
        assertEmpty("the import comes first", questions())
        ExternalSystemApiUtil.getSettings(p, GradleConstants.SYSTEM_ID).linkProject(createLinkSettings(outer, p).apply {
            distributionType = DistributionType.LOCAL
            gradleHome = gradle
            gradleJvm = "#JAVA_HOME"
        })
        fun sync() {
            ExternalSystemUtil.refreshProject(outer.toString(), ImportSpecBuilder(p, GradleConstants.SYSTEM_ID).use(ProgressExecutionMode.MODAL_SYNC).withArguments("--offline"))
            quiet()
        }
        fun modules() = ModuleManager.getInstance(p).modules.map { it.name }.toSortedSet()
        val directory = tree().filterKeys { "/.genki/" in it }
        assertEquals(4, directory.size)
        sync()
        assertEquals(sortedSetOf("outer", "outer.main", "outer.test"), modules())
        setUp(p)
        quiet()
        val runs = runs().size
        sync()
        assertEquals("a re-import keeps the module", sortedSetOf("gokt-genki", "outer", "outer.main", "outer.test"), modules())
        assertEquals("gokt-genki", ProjectFileIndex.getInstance(p).getModuleForFile(vf(outer.resolve(".genki/src/main/kotlin/Main.kt")))?.name)
        assertEquals("and runs nothing", runs, runs().size)
        Files.writeString(script, "rootProject.name = 'outer'\ninclude ':genki'\nproject(':genki').projectDir = file('.genki')\n")
        vf(script).refresh(false, false)
        sync()
        assertEquals("the build covers the directory now", sortedSetOf("outer", "outer.genki", "outer.main", "outer.test"), modules())
        assertEquals("no sync wrote into the directory", directory, tree().filterKeys { "/.genki/" in it })
        assertEquals(1, questions().size)
    }

    // ---- directories come and go

    fun testADirectoryThatAppearsAndGoes() {
        outer.resolve(".genki").toFile().deleteRecursively()
        val p = open()
        quiet()
        assertEmpty(questions())
        vf(outer).children // the Project view has read the directory
        goktDir(".genki")
        vf(outer).refresh(false, true)
        setUp(p)
        val work = GoktWorkDirectory.of(outer.resolve(".genki")).root
        assertTrue(Files.isDirectory(work))
        runWriteAction { vf(outer.resolve(".genki")).delete(this) }
        until("the module goes") { ours(p).isEmpty() }
        until("the work directory goes") { !Files.exists(work) }
        assertNull("asked for again when it comes back", GoktDirectoryChoices.getInstance()[outer.resolve(".genki")])
    }

    fun testRemovedByTheUser() {
        val p = open()
        setUp(p)
        quiet()
        p.service<GoktStandalone>().answer(listOf(outer.resolve(".genki")), false)
        until("the module goes") { ours(p).isEmpty() }
        until("the work directory goes") { !Files.exists(GoktWorkDirectory.of(outer.resolve(".genki")).root) }
        quiet()
        assertEquals(1, questions().size)
    }

    fun testTwoDirectories() {
        goktDir("tools/genki")
        val p = open()
        until("the question") { questions().isNotEmpty() }
        assertEquals("Set up gokotlin in .genki, tools/genki?", questions().single().title)
        click(questions().single(), "Set Up All 2")
        until("both modules") { ours(p) == listOf("gokt-genki", "gokt-tools-genki") }
        quiet()
        assertEquals("one after another, each once", listOf(".genki", "tools/genki"), runs().map { outer.relativize(Path.of(it.first())).toString() })
        assertFalse("runs do not overlap", Files.exists(tools.resolve("overlap")))
    }

    /** The way of P-684: a change of a set-up directory asks the same queue, which runs `gokt bind` and no Gradle. */
    fun testTheQueueRunsGoktBindForASetUpDirectory() {
        val p = open()
        setUp(p)
        quiet()
        val before = runs().size
        p.service<GoktAutoSync>().bind(outer.resolve(".genki"))
        until("the run") { runs().size == before + 1 }
        quiet()
        assertEquals(before + 1, runs().size)
        assertEquals(listOf("gokt-genki"), ours(p))
    }

    // ---- refresh (P-684)

    /** Saves [text] in front of the file, as typing and Save do. */
    private fun type(p: Project, file: Path, text: String) {
        val document = FileDocumentManager.getInstance().getDocument(vf(file))!!
        WriteCommandAction.runWriteCommandAction(p) { document.insertString(0, text) }
        FileDocumentManager.getInstance().saveDocument(document)
    }

    /** Waits for one more run, then asserts that no other one follows. */
    private fun oneMoreRun(what: String, change: () -> Unit) {
        val before = runs().size
        change()
        until(what) { runs().size > before }
        quiet()
        assertEquals(what, before + 1, runs().size)
    }

    private fun noRun(what: String, change: () -> Unit) {
        val before = runs().size
        change()
        quiet()
        assertEquals(what, before, runs().size)
    }

    fun testAChangeRunsGoktBindAndNoGradle() {
        val tasks = CopyOnWriteArrayList<String>()
        ExternalSystemProgressNotificationManager.getInstance().addNotificationListener(object : ExternalSystemTaskNotificationListener {
            override fun onStart(projectPath: String, id: ExternalSystemTaskId) { tasks += projectPath }
        }, testRootDisposable)
        val dir = outer.resolve(".genki")
        val main = dir.resolve("src/main/kotlin/Main.kt")
        val p = open()
        setUp(p)
        quiet()
        oneMoreRun("a new go import") { type(p, main, "import go.strings.toUpper\n") }
        noRun("a save that changes no import") { type(p, main, "// a comment\n") }
        // as a `go get` in a terminal does it: only the refresh of what the VFS has read tells the IDE
        oneMoreRun("go.mod on disk") {
            Files.writeString(dir.resolve("go.mod"), "module example.com/x\n\ngo 1.26\n\nrequire example.com/y v1.0.0\n")
            VfsUtil.markDirtyAndRefresh(false, true, true, vf(outer))
        }
        oneMoreRun("gokt.yaml on disk") {
            Files.writeString(dir.resolve("gokt.yaml"), "source: src/main/kotlin\nbuild:\n  tags: [x]\n")
            VfsUtil.markDirtyAndRefresh(false, true, true, vf(outer))
        }
        GoktSettings.getInstance().runSyncOnChange = false
        noRun("switched off in the settings") { type(p, main, "import go.strings.toLower\n") }
        assertEquals(listOf("bind"), runs().map { it[1] }.distinct())
        assertEmpty("no Gradle and no other external task", tasks)
        assertEmpty(messages())
    }

    fun testASourceDirectoryThatIsNotBelowSrc() {
        gokt(GOOD.replace("src/main/kotlin", "kotlin"))
        val dir = outer.resolve(".genki")
        val file = write(dir.resolve("kotlin/Tool.kt"), "fun tool() {}\n")
        val p = open()
        setUp(p)
        quiet()
        oneMoreRun("a new go import below source:") { type(p, file, "import go.strings.toUpper\n") }
    }

    /** A source directory that the last run did not have is in no module until the next one. */
    fun testTheFirstFileOfANewSourceDirectory() {
        val dir = outer.resolve(".genki")
        dir.resolve("src/test").toFile().deleteRecursively()
        gokt(GOOD.replace("printf 'main\\t%s\\ntest\\t%s\\n' \"${'$'}PWD/src/main/kotlin\" \"${'$'}PWD/src/test/kotlin\"", "for k in main test; do [ -d \"${'$'}PWD/src/${'$'}k/kotlin\" ] && printf '%s\\t%s\\n' ${'$'}k \"${'$'}PWD/src/${'$'}k/kotlin\"; done"))
        val p = open()
        setUp(p)
        quiet()
        val test = write(dir.resolve("src/test/kotlin/MainTest.kt"), "")
        oneMoreRun("the first test file") { type(p, test, "fun t() {}\n") }
        until("the test root") { ProjectFileIndex.getInstance(p).isInTestSourceContent(vf(test)) }
        noRun("the next save of it") { type(p, test, "// a comment\n") }
    }

    // ---- Run / Debug (P-685)

    /** The gutter icons of ours and of the Kotlin plugin need a `fun main`; ours are asked for directly here, all of them in GoktStandaloneRealTest. */
    private fun runIcon(p: Project, file: Path): Boolean {
        IndexingTestUtil.waitUntilIndexesAreReady(p)
        val psi = PsiManager.getInstance(p).findFile(vf(file))!!
        return GoktRunLineMarker().getInfo(psi.findElementAt(psi.text.indexOf("main(") + 1)!!) != null
    }

    fun testNoRunIconInADirectoryWithoutGradleInsideAProject() {
        val main = outer.resolve(".genki/src/main/kotlin/Main.kt")
        val p = open()
        until("the question") { questions().isNotEmpty() }
        assertFalse("not before the answer either", runIcon(p, main))
        setUp(p)
        quiet()
        assertFalse(runIcon(p, main))
        // a Gradle build that covers the directory: as before
        external(p, outer.resolve(".genki"))
        until("the module goes") { ours(p).isEmpty() }
        quiet()
        assertTrue(runIcon(p, main))
    }

    fun testTheRunIconStaysInTheDirectoryThatIsTheProject() {
        outer.resolve(".genki").toFile().deleteRecursively()
        goktDir(".")
        val p = open()
        until("the question") { questions().isNotEmpty() }
        click(questions().single(), "Set Up")
        until("the module") { ours(p).isNotEmpty() }
        quiet()
        assertTrue(runIcon(p, outer.resolve("src/main/kotlin/Main.kt")))
    }

    private companion object {
        /** What a `gokt bind --out <dir>` leaves there ($3), and a mark when two runs overlap. */
        val GOOD = """
            mkdir "${'$'}(dirname "${'$'}0")/busy" 2>/dev/null || touch "${'$'}(dirname "${'$'}0")/overlap"
            mkdir -p "${'$'}3/bindings/go" "${'$'}3/stdlib/kotlin"
            echo 'package go.os' > "${'$'}3/bindings/go/os.kt"
            echo 'package kotlin' > "${'$'}3/stdlib/kotlin/Io.kt"
            printf 'main\t%s\ntest\t%s\n' "${'$'}PWD/src/main/kotlin" "${'$'}PWD/src/test/kotlin" > "${'$'}3/sources.txt"
            rmdir "${'$'}(dirname "${'$'}0")/busy"
        """.trimIndent()
    }
}

/** `TrustedProjects.TRUST_HEADLESS_DISABLED_PROPERTY`, a constant that IntelliJ 2026.2 does not have. */
private const val TRUST_DISABLED = "idea.trust.headless.disabled"
