package gokotlin.intellij

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.vfs.AsyncFileListener
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.newvfs.events.VFileContentChangeEvent
import com.intellij.openapi.vfs.newvfs.events.VFileCopyEvent
import com.intellij.openapi.vfs.newvfs.events.VFileCreateEvent
import com.intellij.openapi.vfs.newvfs.events.VFileDeleteEvent
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.openapi.vfs.newvfs.events.VFileMoveEvent
import com.intellij.openapi.vfs.newvfs.events.VFilePropertyChangeEvent
import java.nio.file.Path

/**
 * P-683: gokotlin directories that appear or go while a project is open: a `gokt.yaml` or `go.mod` that is created, deleted, moved or renamed, and a directory of which that happens
 * (a branch switch). A change of their content is no matter here: it is a refresh (P-684).
 */
class GoktStandaloneFileListener : AsyncFileListener {
    override fun prepareChange(events: List<VFileEvent>): AsyncFileListener.ChangeApplier? {
        val appeared = LinkedHashSet<String>()
        var gone = false
        for (e in events) {
            if (e is VFileContentChangeEvent || (e is VFilePropertyChangeEvent && !e.isRename)) continue
            val file = e.file
            val isDirectory = if (e is VFileCreateEvent) e.isDirectory else file?.isDirectory == true
            val name = e.path.substringAfterLast('/')
            if (!isDirectory && name !in FILES && !(e is VFilePropertyChangeEvent && e.oldValue in FILES)) continue
            if (e !is VFileCreateEvent && e !is VFileCopyEvent) gone = true
            if (e is VFileDeleteEvent) continue
            val path = when (e) {
                is VFileMoveEvent -> e.newPath
                is VFilePropertyChangeEvent -> e.newPath
                else -> e.path
            }
            appeared += if (isDirectory) path else path.substringBeforeLast('/')
        }
        if (appeared.isEmpty() && !gone) return null
        return object : AsyncFileListener.ChangeApplier {
            override fun afterVfsChange() {
                for (project in ProjectManager.getInstance().openProjects) {
                    if (project.isDisposed) continue
                    val base = project.basePath ?: continue
                    val here = appeared.filter { it == base || it.startsWith("$base/") }.map { Path.of(it) }
                    if (here.isNotEmpty()) project.service<GoktStandalone>().search(here) else if (gone) project.service<GoktStandalone>().request()
                }
            }
        }
    }

    private companion object {
        val FILES = setOf("gokt.yaml", "go.mod")
    }
}

/** The two actions on a `gokt.yaml` or its directory in the Project view, for a directory that no Gradle import covers. */
abstract class GoktStandaloneAction : AnAction() {
    override fun getActionUpdateThread() = ActionUpdateThread.BGT

    protected abstract fun isVisible(standalone: GoktStandalone, dir: Path): Boolean
    protected abstract fun perform(standalone: GoktStandalone, dir: Path)

    override fun update(e: AnActionEvent) {
        val project = e.project
        val dir = project?.let { directory(it, e.getData(CommonDataKeys.VIRTUAL_FILE)) }
        e.presentation.isEnabledAndVisible = dir != null && !GoktStandalone.isImported(project, dir) && isVisible(project.service<GoktStandalone>(), dir)
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        perform(project.service<GoktStandalone>(), directory(project, e.getData(CommonDataKeys.VIRTUAL_FILE)) ?: return)
    }

    /** The gokotlin directory that [file] is, or whose `gokt.yaml` it is; below the project's directory. */
    private fun directory(project: Project, file: VirtualFile?): Path? {
        val base = project.basePath ?: return null
        val dir = (if (file?.name == "gokt.yaml") file.parent else file)?.takeIf { it.isDirectory && it.isInLocalFileSystem } ?: return null
        if (dir.findChild("gokt.yaml") == null || dir.findChild("go.mod") == null || (dir.path != base && !dir.path.startsWith("$base/"))) return null
        return dir.toNioPath()
    }
}

/** Set up the analysis without Gradle, also after "Don't Ask Again"; in a directory that is set up: another `gokt bind` (after a failure that is solved now). */
class GoktSetUpAction : GoktStandaloneAction() {
    override fun isVisible(standalone: GoktStandalone, dir: Path) = true
    override fun perform(standalone: GoktStandalone, dir: Path) = standalone.answer(listOf(dir), true)
}

/** Take it back: the module and the work directory go, and the plugin does not ask again. */
class GoktRemoveSetUpAction : GoktStandaloneAction() {
    override fun isVisible(standalone: GoktStandalone, dir: Path) = standalone.isSetUp(dir)
    override fun perform(standalone: GoktStandalone, dir: Path) = standalone.answer(listOf(dir), false)
}
