package gokotlin.intellij

import com.intellij.openapi.fileEditor.impl.text.TextEditorProvider
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ex.ProjectManagerEx
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.extensions.ExtensionPointName
import com.intellij.platform.backend.workspace.WorkspaceModel
import com.intellij.platform.backend.workspace.WorkspaceModelSerializerHook
import com.intellij.platform.workspace.jps.entities.ModuleEntity
import com.intellij.platform.workspace.storage.EntityStorage
import com.intellij.platform.workspace.storage.SerializationResult
import com.intellij.platform.workspace.storage.impl.serialization.EntityStorageSerializerImpl
import com.intellij.workspaceModel.ide.impl.WorkspaceModelCacheSerializer
import org.jetbrains.kotlin.idea.facet.KotlinFacet
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import java.nio.file.Files
import java.nio.file.Path

/**
 * ADR-0067 (P-465, P-683): what the IDE model without Gradle rests on. A module made through the workspace model ([GoktWorkspaceModules]) with the
 * compiler arguments of ADR-0010 is analysed like a Gradle-imported one, owns its sources inside another module's content, and is not written
 * to the project. The stubs are written by hand in the shape of `gokt bind`, the stdlib is the repository's `stdlib/src`.
 */
class GoktWorkspaceModuleTest : GoktAnalysisTestCase() {
    private val main = """
        import go.os.getgid
        import gokotlin.text.graphemes

        value class Id(val n: Int)

        fun main() {
            defer { println("end") }
            println("abc".graphemes().count() + getgid())
            val wrong: Int = "text"
            val jdk: java.lang.String? = null
            missing()
        }
    """.trimIndent() + "\n"

    /** The three errors of [main] (a headless highlighting run describes an error by its name), and nothing else. */
    private val expected = listOf("[INITIALIZER_TYPE_MISMATCH]", "[UNRESOLVED_REFERENCE]", "[UNRESOLVED_REFERENCE]")

    private val stub = """
        @file:Suppress("WRONG_MODIFIER_TARGET", "NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "WRONG_EXTERNAL_DECLARATION")
        package go.os

        @gokotlin.GoName(name = "Getgid", pkg = "os", results = 1)
        public external fun getgid(): Int
    """.trimIndent() + "\n"

    /** A project directory with `.genki/`, and its work directory (stubs, stdlib) outside of it. */
    private inner class Fixture {
        val outer: Path = createTempDirectory().toPath()
        val work: Path = Files.createDirectories(GoktWorkDirectory.parent().resolve(createTempDirectory().name)) // where the plugin knows its modules by
        val sources: Path = write(outer.resolve(".genki/src/main/kotlin/Main.kt"), main).parent
        val stubs: Path = write(work.resolve("bindings/go/os.kt"), stub).parent.parent
        val stdlib: Path = work.resolve("stdlib")
        val file: Path = sources.resolve("Main.kt")

        init {
            write(outer.resolve(".genki/gokt.yaml"), "source: src/main/kotlin\n")
            write(outer.resolve(".genki/go.mod"), "module example.com/genki\n\ngo 1.26\n")
            Path.of(System.getProperty("gokt.repoRoot"), "stdlib/src").toFile().copyRecursively(stdlib.toFile())
            listOf(outer, work).forEach { VfsUtil.markDirtyAndRefresh(false, true, true, vf(it)) }
        }

        fun spec(name: String = "gokt-genki") = GoktModuleSpec(name, listOf(sources, stubs, stdlib).map { GoktRoot(it) })

        fun addModule(p: Project, arguments: List<String>? = GoktWorkspaceModules.ARGUMENTS): Module {
            GoktWorkspaceModules.apply(p, listOf(spec()), arguments = arguments)
            return ModuleManager.getInstance(p).findModuleByName("gokt-genki")!!
        }
    }

    fun testAnalysisAsInAGradleImportedProject() {
        val f = Fixture()
        val module = f.addModule(project)
        assertEquals(expected, errors(project, f.file))
        assertEquals(setOf(f.stdlib.resolve("kotlin/Io.kt")), targets(project, f.file, "println"))
        assertEquals(setOf(f.stdlib.resolve("gokotlin/Text.kt")), targets(project, f.file, "graphemes"))
        assertEquals(setOf(f.stubs.resolve("go/os.kt")), targets(project, f.file, "getgid"))
        assertTrue("the gokotlin SDK: no JDK class", GoktSdk.isGoktSdk(com.intellij.openapi.roots.ModuleRootManager.getInstance(module).sdk))
        assertEmpty(errors(project, f.stdlib.resolve("kotlin/String.kt")))
        assertEmpty("no editor banner (Setup SDK, Configure Kotlin, ...)", banners(f.file))
    }

    private fun banners(path: Path): List<String> {
        val file = vf(path)
        val editor = TextEditorProvider.getInstance().createEditor(project, file)
        try {
            return EditorNotificationProvider.EP_NAME.getExtensions(project)
                .mapNotNull { (it.collectNotificationData(project, file)?.apply(editor) as EditorNotificationPanel?)?.text }
        } finally {
            Disposer.dispose(editor)
        }
    }

    /** The control: without the arguments the same module is red, so the facet is what carries them. */
    fun testTheArgumentsComeFromTheFacet() {
        val f = Fixture()
        f.addModule(project, arguments = null)
        val found = errors(project, f.file)
        assertTrue("$found", found.size > expected.size)
        // the `value class` without -XXLanguage:+FullValueClasses: the first is what IntelliJ 2026.3 reports, the second 2026.2
        assertTrue("$found", found.any { it == "[VALUE_CLASS_WITHOUT_JVM_INLINE_ANNOTATION]" || it == "[UNSUPPORTED_FEATURE]" })
    }

    /**
     * P-514: the facet switches `IntrinsicConstEvaluation` off like `Session.kt`: a `const val` that gokt refuses is red in the editor too. IntelliJ 2026.2 reports it without
     * the switch as well, so the switches of the facet are asserted by themselves.
     */
    fun testAConstantThatGoktRefusesIsAnError() {
        val f = Fixture()
        write(f.file, "const val BIG = 4294967295u + 1u\n")
        VfsUtil.markDirtyAndRefresh(false, true, true, vf(f.outer))
        val module = f.addModule(project)
        assertEquals(listOf("[CONST_VAL_WITH_NON_CONST_INITIALIZER]"), errors(project, f.file))
        val settings = KotlinFacet.get(module)!!.configuration.settings
        assertEquals(
            listOf("-XXLanguage:+FullValueClasses", "-XXLanguage:-IntrinsicConstEvaluation"),
            settings.compilerArguments!!.internalArguments.map { it.stringRepresentation }.sorted(),
        )
    }

    fun testOwnsItsSourcesInAPlainDirectory() = inside(sourceRoot = false, exclude = false)
    fun testOwnsItsSourcesInsideAnOuterSourceRoot() = inside(sourceRoot = true, exclude = false)
    fun testOwnsItsSourcesInsideAnExcludedDirectory() = inside(sourceRoot = false, exclude = true)

    private fun inside(sourceRoot: Boolean, exclude: Boolean) {
        val f = Fixture()
        fun tree() = f.outer.resolve(".genki").toFile().walkTopDown().filter { it.isFile }.associate { it.path to it.readText() }
        val before = tree()
        val p = PlatformTestUtil.loadAndOpenProject(f.outer, testRootDisposable)
        val outer = doCreateRealModuleIn("outer", p, moduleType)
        ModuleRootModificationUtil.updateModel(outer) { model ->
            val entry = model.addContentEntry(vf(f.outer))
            if (sourceRoot) entry.addSourceFolder(vf(f.outer), false)
            if (exclude) entry.addExcludeFolder(vf(f.outer.resolve(".genki")))
        }
        f.addModule(p)
        assertEquals(expected, errors(p, f.file))
        assertEquals("gokt-genki", ProjectFileIndex.getInstance(p).getModuleForFile(vf(f.file))?.name)

        PlatformTestUtil.saveProject(p, true)
        val model = f.outer.toFile().walkTopDown().filter { it.isFile && (it.extension == "iml" || "/.idea/" in it.path) }.toList()
        assertTrue("the outer module is saved (control)", model.any { it.name == "modules.xml" && "outer.iml" in it.readText() })
        assertEmpty(model.filter { "gokt-genki" in it.readText() || f.work.toString() in it.readText() })
        assertEquals(before, tree())

        ProjectManagerEx.getInstanceEx().forceCloseProject(p)
        val again = PlatformTestUtil.loadAndOpenProject(f.outer, testRootDisposable)
        assertEquals(listOf("outer"), ModuleManager.getInstance(again).modules.map { it.name })
    }

    /** Two projects in one window, each with its own copy of the stubs and the stdlib. */
    fun testTwoProjects() {
        val projects = listOf(Fixture(), Fixture())
        GoktWorkspaceModules.apply(project, projects.mapIndexed { i, f -> f.spec("gokt-$i") })
        projects.forEachIndexed { i, f ->
            assertEquals(expected, errors(project, f.file))
            assertEquals(setOf(f.stdlib.resolve("kotlin/Io.kt")), targets(project, f.file, "println"))
            assertEquals("gokt-$i", ProjectFileIndex.getInstance(project).getModuleForFile(vf(f.stdlib.resolve("kotlin/Io.kt")))?.name)
        }
    }

    /**
     * The IDE keeps the model of the whole project in a cache: an entity source that the cache cannot write would cost the project its cache. The platform's hooks take our module
     * out (so the plugin adds it at every open), and what is left can be written and read.
     */
    fun testTheModuleDoesNotKeepTheIdeFromCachingTheProject() {
        createModule("outer")
        Fixture().addModule(project)
        fun modules(s: EntityStorage) = s.entities(ModuleEntity::class.java).map { it.name }.toSet()
        val model = WorkspaceModel.getInstance(project)
        assertTrue("gokt-genki" in modules(model.currentSnapshot))
        val hooks = ExtensionPointName<WorkspaceModelSerializerHook>("com.intellij.workspaceModel.serializerHook").extensionList
        val snapshot = hooks.fold(model.currentSnapshot) { s, hook -> hook.beforeSerialization(s) }
        val serializer = EntityStorageSerializerImpl(WorkspaceModelCacheSerializer.PluginAwareEntityTypesResolver, model.getVirtualFileUrlManager(), null, "test")
        val file = createTempDirectory().toPath().resolve("cache.data")
        val result = serializer.serializeCache(file, snapshot)
        if (result is SerializationResult.Fail) throw AssertionError("not written", result.problem)
        val again = modules(serializer.deserializeCache(file).getOrThrow()!!)
        assertTrue("$again", "outer" in again && "gokt-genki" !in again)
    }
}
