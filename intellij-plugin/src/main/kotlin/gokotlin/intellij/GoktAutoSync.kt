package gokotlin.intellij

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileDocumentManagerListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.project.guessProjectForFile
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.AsyncFileListener
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.newvfs.events.VFileCopyEvent
import com.intellij.openapi.vfs.newvfs.events.VFileCreateEvent
import com.intellij.openapi.vfs.newvfs.events.VFileContentChangeEvent
import com.intellij.openapi.vfs.newvfs.events.VFileDeleteEvent
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.openapi.vfs.newvfs.events.VFileMoveEvent
import com.intellij.util.Alarm
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/**
 * P-436: runs `goktSync` (and refreshes the stub files in the VFS) when `go.mod` or `gokt.yaml` of a gokotlin project directory changes, or when the set
 * of `import go.*` lines of a Kotlin file under `src/` changes on save. One [GoktSyncQueue] per project directory: debounced, single-flight, changes
 * during a run schedule one more. The decisions are in [GoktAutoSyncPlan]; the run, the refresh and the re-import in [GoktSyncRunner.runAuto].
 */
@Service(Service.Level.PROJECT)
class GoktAutoSync(private val project: Project) : Disposable {
    private val queues = ConcurrentHashMap<String, GoktSyncQueue>()
    private val imports = ConcurrentHashMap<String, Set<String>>()
    private val alarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)

    /** A relevant change in [dir] (a project directory); safe from any thread. */
    fun request(dir: Path) {
        if (project.isDisposed || !GoktSettings.getInstance().runSyncOnChange) return
        if (!GoktModuleSdk.isGoktProjectDir(dir) && !java.nio.file.Files.isRegularFile(dir.resolve("go.mod"))) return
        val key = dir.toString()
        val queue = queues.computeIfAbsent(key) { GoktSyncQueue() }
        val arm = synchronized(queue) { queue.request() }
        if (arm) arm(key, queue)
    }

    private fun arm(key: String, queue: GoktSyncQueue) {
        alarm.addRequest({ fire(key, queue) }, GoktAutoSyncPlan.DEBOUNCE_MS, ModalityState.nonModal())
    }

    private fun fire(key: String, queue: GoktSyncQueue) {
        if (project.isDisposed || !synchronized(queue) { queue.fire() }) return
        val started = GoktSyncRunner.runAuto(project, Path.of(key)) {
            if (synchronized(queue) { queue.finished() }) arm(key, queue)
        }
        if (!started) { // the sync after a Gradle import is in flight: try again later, not counted as a chain
            synchronized(queue) { queue.busy() }
            arm(key, queue)
        }
    }

    /** A saved [document] of [file]: a changed set of `import go.*` lines asks for a run. */
    fun documentSaving(file: VirtualFile, document: Document) {
        if (!GoktSettings.getInstance().runSyncOnChange) return
        val dir = projectDirOf(file) ?: return
        val path = file.path
        val relative = Path.of(dir).relativize(Path.of(path)).toString()
        if (!GoktAutoSyncPlan.isSourceFile(relative)) return
        val after = GoktAutoSyncPlan.goImports(document.immutableCharSequence)
        // no baseline yet: the file as it is on disk (the save has not written yet)
        val before = imports.put(path, after) ?: runCatching { GoktAutoSyncPlan.goImports(String(file.contentsToByteArray(), file.charset)) }.getOrNull()
        if (GoktAutoSyncPlan.importsChanged(before, after)) request(Path.of(dir))
    }

    private fun projectDirOf(file: VirtualFile): String? {
        val base = project.basePath ?: return null
        if (!file.path.startsWith("$base/")) return null
        return generateSequence(file.parent) { it.parent }
            .takeWhile { it.path == base || it.path.startsWith("$base/") }
            .firstOrNull { GoktModuleSdk.isGoktProjectDir(Path.of(it.path)) }?.path
    }

    override fun dispose() { queues.clear(); imports.clear() }
}

/** The VFS side: a change, creation, deletion, copy or move of a `go.mod` / `gokt.yaml` outside `build/`, `gen/` and `.gradle/`. */
class GoktAutoSyncFileListener : AsyncFileListener {
    override fun prepareChange(events: List<VFileEvent>): AsyncFileListener.ChangeApplier? {
        val paths = events.mapNotNull { e ->
            when (e) {
                is VFileContentChangeEvent, is VFileCreateEvent, is VFileDeleteEvent -> e.path
                is VFileCopyEvent -> e.path
                is VFileMoveEvent -> e.path
                else -> null
            }
        }.filter { p -> GoktAutoSyncPlan.triggerDir(p, null) != null }
        if (paths.isEmpty()) return null
        return object : AsyncFileListener.ChangeApplier {
            override fun afterVfsChange() {
                for (project in ProjectManager.getInstance().openProjects) {
                    if (project.isDisposed) continue
                    val base = project.basePath ?: continue
                    for (p in paths) {
                        val dir = GoktAutoSyncPlan.triggerDir(p, base) ?: continue
                        if (dir == base || dir.startsWith("$base/")) project.service<GoktAutoSync>().request(Path.of(dir))
                    }
                }
            }
        }
    }
}

/** The save side: `import go.*` lines of a Kotlin file changed. */
class GoktAutoSyncDocumentListener : FileDocumentManagerListener {
    override fun beforeDocumentSaving(document: Document) {
        val file = FileDocumentManager.getInstance().getFile(document) ?: return
        if (file.extension != "kt") return
        val project = guessProjectForFile(file) ?: return
        if (project.isDisposed) return
        project.service<GoktAutoSync>().documentSaving(file, document)
    }
}
