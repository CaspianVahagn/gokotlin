package gokotlin.intellij

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.fileEditor.impl.text.TextEditorProvider
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ex.ProjectManagerEx
import com.intellij.openapi.projectRoots.ProjectJdkTable
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.HeavyPlatformTestCase
import com.intellij.testFramework.IndexingTestUtil
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.impl.CodeInsightTestFixtureImpl
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import org.jetbrains.kotlin.analysis.api.permissions.KaAllowAnalysisOnEdt
import org.jetbrains.kotlin.analysis.api.permissions.allowAnalysisOnEdt
import org.jetbrains.kotlin.idea.references.mainReference
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-465 spike (ADR-0067): what the IDE model without Gradle rests on. A module made through the workspace model ([addWorkspaceModule]) with the
 * compiler arguments of ADR-0010 is analysed like a Gradle-imported one, owns its sources inside another module's content, and is not written
 * to the project. The stubs are written by hand in the shape of `gokt bind`, the stdlib is the repository's `stdlib/src`.
 */
@OptIn(KaAllowAnalysisOnEdt::class)
class GoktWorkspaceModuleTest : HeavyPlatformTestCase() {
    override fun tearDown() {
        try {
            runWriteAction {
                val table = ProjectJdkTable.getInstance()
                table.getSdksOfType(GoktSdkType.getInstance()).forEach { table.removeJdk(it) }
            }
        } finally {
            super.tearDown()
        }
    }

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
        val work: Path = createTempDirectory().toPath()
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

        fun addModule(p: Project, name: String = "gokt-genki") = addWorkspaceModule(p, name, listOf(sources, stubs, stdlib))
    }

    private fun write(path: Path, text: String): Path {
        Files.createDirectories(path.parent)
        return Files.writeString(path, text)
    }

    private fun vf(p: Path): VirtualFile = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(p) ?: error("no $p")

    private fun settle(p: Project) {
        PsiDocumentManager.getInstance(p).commitAllDocuments()
        IndexingTestUtil.waitUntilIndexesAreReady(p)
    }

    private fun errors(p: Project, path: Path): List<String> {
        settle(p)
        val psi = PsiManager.getInstance(p).findFile(vf(path))!!
        val doc = PsiDocumentManager.getInstance(p).getDocument(psi)!!
        val editor = EditorFactory.getInstance().createEditor(doc, p)
        try {
            val infos = CodeInsightTestFixtureImpl.instantiateAndRun(psi, editor, IntArray(0), false)
            return infos.filter { it.severity >= HighlightSeverity.ERROR }.sortedBy { it.startOffset }.map { it.description }
        } finally {
            EditorFactory.getInstance().releaseEditor(editor)
        }
    }

    private fun targets(p: Project, path: Path, name: String): Set<Path?> = allowAnalysisOnEdt {
        val psi = PsiManager.getInstance(p).findFile(vf(path)) as KtFile
        PsiTreeUtil.findChildrenOfType(psi, KtNameReferenceExpression::class.java).filter { it.getReferencedName() == name }
            .map { ref -> ref.mainReference.resolve()?.containingFile?.virtualFile?.toNioPath() }.toSet()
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
        addWorkspaceModule(project, "gokt-genki", listOf(f.sources, f.stubs, f.stdlib), arguments = null)
        val found = errors(project, f.file)
        assertTrue("$found", found.size > expected.size)
        assertTrue("$found", "[VALUE_CLASS_WITHOUT_JVM_INLINE_ANNOTATION]" in found)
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
        projects.forEachIndexed { i, f -> f.addModule(project, "gokt-$i") }
        projects.forEachIndexed { i, f ->
            assertEquals(expected, errors(project, f.file))
            assertEquals(setOf(f.stdlib.resolve("kotlin/Io.kt")), targets(project, f.file, "println"))
            assertEquals("gokt-$i", ProjectFileIndex.getInstance(project).getModuleForFile(vf(f.stdlib.resolve("kotlin/Io.kt")))?.name)
        }
    }
}
