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
 * of `import go.*` lines of a Kotlin file under `src/` changes on save. For a directory without Gradle ([GoktStandalone]) the run is `gokt bind` (P-684). One [GoktSyncQueue] per IDE project (P-464: a branch switch changes many `go.mod` at once): debounced, single-flight, changes
 * during a run schedule one more. The decisions are in [GoktAutoSyncPlan]; the run, the refresh and the re-import in [GoktSyncRunner.runAuto].
 */
@Service(Service.Level.PROJECT)
class GoktAutoSync(private val project: Project) : Disposable {
    private val queue = GoktSyncQueue()
    private val changed = linkedSetOf<Path>() // the directories of the next run, guarded by queue
    private val imports = ConcurrentHashMap<String, Set<String>>()
    private val outside = ConcurrentHashMap.newKeySet<String>()
    private val alarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)

    /** A relevant change in [dir] (a project directory); safe from any thread. */
    fun request(dir: Path) {
        if (project.isDisposed || !GoktSettings.getInstance().runSyncOnChange) return
        if (!GoktModuleSdk.isGoktProjectDir(dir) && !java.nio.file.Files.isRegularFile(dir.resolve("go.mod"))) return
        enqueue(dir)
    }

    /** P-683: `gokt bind` for [dir], a directory set up without Gradle ([GoktStandalone]), whatever the setting for changes says. */
    fun bind(dir: Path) { if (!project.isDisposed) enqueue(dir) }

    private fun enqueue(dir: Path) {
        val arm = synchronized(queue) { changed.add(dir); queue.request() }
        if (arm) arm()
    }

    private fun arm() {
        alarm.addRequest(::fire, GoktAutoSyncPlan.DEBOUNCE_MS, ModalityState.nonModal())
    }

    private fun fire() {
        if (project.isDisposed) return
        val dirs = synchronized(queue) { if (queue.fire()) changed.toList().also { changed.clear() } else return }
        val done = { if (synchronized(queue) { queue.finished() }) arm() }
        // P-683: a directory without Gradle gets a gokt bind, the others one goktSync after it
        val standalone = project.service<GoktStandalone>()
        val (own, gradle) = dirs.partition(standalone::isSetUp)
        val started = if (own.isEmpty()) GoktSyncRunner.runAuto(project, gradle, done) else standalone.bind(own) {
            if (gradle.isEmpty()) done()
            else if (!GoktSyncRunner.runAuto(project, gradle, done)) {
                synchronized(queue) { changed.addAll(gradle); queue.request() }
                done()
            }
        }
        if (!started) { // the sync after a Gradle import is in flight: try again later, not counted as a chain
            synchronized(queue) { changed.addAll(dirs); queue.busy() }
            arm()
        }
    }

    /** A saved [document] of [file]: a changed set of `import go.*` lines asks for a run. */
    fun documentSaving(file: VirtualFile, document: Document) {
        if (!GoktSettings.getInstance().runSyncOnChange) return
        val path = file.path
        val standalone = project.service<GoktStandalone>()
        // P-684: the last `gokt bind` named the source directories of a directory without Gradle; else the convention is src/
        val own = standalone.directoryOfSource(Path.of(path))
        val dir = own ?: projectDirOf(file)?.let { Path.of(it) }?.takeIf { GoktAutoSyncPlan.isSourceFile(it.relativize(Path.of(path)).toString()) } ?: return
        val after = GoktAutoSyncPlan.goImports(document.immutableCharSequence)
        // no baseline yet: the file as it is on disk (the save has not written yet)
        val before = imports.put(path, after) ?: runCatching { GoktAutoSyncPlan.goImports(String(file.contentsToByteArray(), file.charset)) }.getOrNull()
        // P-684: the first file of a source directory that the last run did not have (a first test) is in no module until the next run
        val newRoot = own == null && standalone.isSetUp(dir) && outside.add(path)
        if (newRoot || GoktAutoSyncPlan.importsChanged(before, after)) request(dir)
    }

    private fun projectDirOf(file: VirtualFile): String? {
        val base = project.basePath ?: return null
        if (!file.path.startsWith("$base/")) return null
        return generateSequence(file.parent) { it.parent }
            .takeWhile { it.path == base || it.path.startsWith("$base/") }
            .firstOrNull { GoktModuleSdk.isGoktProjectDir(Path.of(it.path)) }?.path
    }

    override fun dispose() { imports.clear(); outside.clear() }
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
        // by the project's directory, as the file listener does: a new file of a source directory that no module has yet belongs to no project (P-684)
        for (project in ProjectManager.getInstance().openProjects) {
            val base = project.basePath ?: continue
            if (!project.isDisposed && file.path.startsWith("$base/")) project.service<GoktAutoSync>().documentSaving(file, document)
        }
    }
}
