package gokotlin.intellij

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.project.Project
import com.intellij.openapi.projectRoots.ProjectJdkTable
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.HeavyPlatformTestCase
import com.intellij.testFramework.IndexingTestUtil
import com.intellij.testFramework.fixtures.impl.CodeInsightTestFixtureImpl
import org.jetbrains.kotlin.analysis.api.permissions.KaAllowAnalysisOnEdt
import org.jetbrains.kotlin.analysis.api.permissions.allowAnalysisOnEdt
import org.jetbrains.kotlin.idea.references.mainReference
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import java.nio.file.Files
import java.nio.file.Path

/** A test that analyses files in a module of the plugin; the gokotlin SDKs that it made are removed at the end. */
@OptIn(KaAllowAnalysisOnEdt::class)
abstract class GoktAnalysisTestCase : HeavyPlatformTestCase() {
    override fun tearDown() {
        try {
            runWriteAction {
                val table = ProjectJdkTable.getInstance()
                table.getSdksOfType(GoktSdkType.getInstance()).forEach { table.removeJdk(it) }
            }
            GoktWorkDirectory.parent().toFile().deleteRecursively()
        } finally {
            super.tearDown()
        }
    }

    protected fun write(path: Path, text: String): Path {
        Files.createDirectories(path.parent)
        return Files.writeString(path, text)
    }

    protected fun vf(p: Path): VirtualFile = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(p) ?: error("no $p")

    protected fun settle(p: Project) {
        PsiDocumentManager.getInstance(p).commitAllDocuments()
        IndexingTestUtil.waitUntilIndexesAreReady(p)
    }

    /** The errors of a highlighting run of the file, by name, in the order of the text. */
    protected fun errors(p: Project, path: Path): List<String> {
        settle(p)
        val psi = PsiManager.getInstance(p).findFile(vf(path))!!
        val doc = PsiDocumentManager.getInstance(p).getDocument(psi)!!
        val editor = EditorFactory.getInstance().createEditor(doc, p)
        try {
            val infos = CodeInsightTestFixtureImpl.instantiateAndRun(psi, editor, IntArray(0), false)
            return infos.filter { it.severity >= HighlightSeverity.ERROR }.sortedBy { it.startOffset }.map { DIAGNOSTIC.find(it.description)?.value ?: it.description }
        } finally {
            EditorFactory.getInstance().releaseEditor(editor)
        }
    }

    /** The files that the references named [name] in the file lead to. */
    protected fun targets(p: Project, path: Path, name: String): Set<Path?> = allowAnalysisOnEdt {
        val psi = PsiManager.getInstance(p).findFile(vf(path)) as KtFile
        PsiTreeUtil.findChildrenOfType(psi, KtNameReferenceExpression::class.java).filter { it.getReferencedName() == name }
            .map { ref -> ref.mainReference.resolve()?.containingFile?.virtualFile?.toNioPath() }.toSet()
    }
}

/** `[UNRESOLVED_REFERENCE]`: IntelliJ 2026.2 writes the message of the diagnostic after its name, 2026.3 does not. */
private val DIAGNOSTIC = Regex("^\\[[A-Z0-9_]+]")
