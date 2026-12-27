package gokotlin.intellij

import com.intellij.execution.ExecutionException
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.execution.process.ProcessOutput
import com.intellij.ide.trustedProjects.TrustedProjects
import com.intellij.ide.trustedProjects.TrustedProjectsListener
import com.intellij.notification.Notification
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.EDT
import com.intellij.openapi.application.readAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.externalSystem.util.ExternalSystemApiUtil
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.progress.coroutineToIndicator
import com.intellij.openapi.project.ModuleListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ModuleRootEvent
import com.intellij.openapi.roots.ModuleRootListener
import com.intellij.openapi.roots.impl.DirectoryIndexExcludePolicy
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.platform.backend.workspace.WorkspaceModel
import com.intellij.platform.ide.progress.withBackgroundProgress
import com.intellij.platform.workspace.jps.entities.ModuleEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/**
 * P-683 (ADR-0067): the gokotlin directories of a project that no Gradle import covers (`.genki/`, `tools/x/`). They are found on the disk ([GoktDirectoryScan]); when the project
 * is trusted and the user agreed for the directory ([GoktDirectoryChoices]), `gokt bind --out` fills a work directory in the IDE's system directory ([GoktWorkDirectory]) and the
 * directory gets a module ([GoktWorkspaceModules]). Until then nothing runs. The module goes away when a Gradle import covers the directory, or it or the agreement is gone.
 *
 * [check] compares the wish with what is there and is safe to run at any time; every event only asks for it. `gokt bind` runs through [GoktAutoSync], in the one queue of the
 * project ([bind]), also after a change of `go.mod`, `gokt.yaml` or the go imports of a source file (P-684).
 */
@Service(Service.Level.PROJECT)
class GoktStandalone(private val project: Project, private val scope: CoroutineScope) {
    /** [dir] is the path below the project as the IDE names it, [real] the one without links: the key of the answer and of the work directory. */
    private class Directory(val dir: Path, val real: Path, val label: String) {
        val work: GoktWorkDirectory = GoktWorkDirectory.of(real)
    }

    private val base: Path? = project.basePath?.let { Path.of(it) }
    private val signal = Channel<Unit>(Channel.CONFLATED)
    private val toSearch = linkedSetOf<Path>() // guarded by itself

    // the state of check(), guarded by checking
    private val checking = Mutex()
    private val candidates = sortedMapOf<Path, Directory>()
    private val bindAsked = mutableSetOf<Path>()
    private val asked = mutableSetOf<Path>()
    private var prompt: Prompt? = null
    private var first = true
    private var untrustedTold = false

    @Volatile private var active: Map<Path, Directory> = emptyMap()
    @Volatile private var ownSources: Map<Path, Path> = emptyMap() // source root of a set up directory -> the directory
    @Volatile private var runOff: Set<Path> = emptySet()
    private var watched: Set<Path> = emptySet() // guarded by checking
    private var watches: Set<LocalFileSystem.WatchRequest> = emptySet() // guarded by checking
    private val told = ConcurrentHashMap<Path, String>()

    private class Prompt(val notification: Notification, val open: Set<Path>)

    /** Whether [dir] is a directory that the plugin analyses without Gradle: `gokt bind` keeps it current, not `goktSync`. */
    fun isSetUp(dir: Path): Boolean = dir in active

    /** P-684: the set up directory whose own sources contain [file], which `source:` of its gokt.yaml can put anywhere below it; the deepest one. */
    fun directoryOfSource(file: Path): Path? = ownSources.let { roots -> generateSequence(file.parent) { it.parent }.firstNotNullOfOrNull { roots[it] } }

    /**
     * P-685 (ADR-0067, owner decision 4): no Run / Debug icon on `fun main` in [dir], a gokotlin directory without Gradle inside the project: a run would write `gen/` and `build/`
     * into it. The directory that was opened as the project is the program the user works on and keeps them.
     */
    fun isRunOff(dir: Path): Boolean = dir in runOff

    /** The first search, then a [check] after each event. Called once, when the project is open. */
    fun start() {
        scope.coroutineContext[Job]?.invokeOnCompletion { if (watches.isNotEmpty()) LocalFileSystem.getInstance().removeWatchedRoots(watches) }
        scope.launch { listen(base ?: return@launch) }
    }

    private suspend fun listen(base: Path) {
        withContext(Dispatchers.IO) {
            GoktDirectoryChoices.getInstance().prune()
            GoktWorkDirectory.prune()
        }
        project.messageBus.connect(scope).run {
            subscribe(ModuleRootListener.TOPIC, object : ModuleRootListener { override fun rootsChanged(event: ModuleRootEvent) = request() })
            subscribe(ModuleListener.TOPIC, object : ModuleListener {
                override fun modulesAdded(project: Project, modules: List<com.intellij.openapi.module.Module>) = request()
                override fun moduleRemoved(project: Project, module: com.intellij.openapi.module.Module) = request()
            })
        }
        ApplicationManager.getApplication().messageBus.connect(scope).subscribe(TrustedProjectsListener.TOPIC, object : TrustedProjectsListener {
            override fun onProjectTrusted(project: Project) { if (project === this@GoktStandalone.project) request() }
            override fun onProjectUntrusted(project: Project) { if (project === this@GoktStandalone.project) request() }
        })
        search(listOf(base))
        for (event in signal) {
            try {
                check()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LOG.error(e) // the next event tries again
            }
            delay(QUIET_MS) // a sync or a branch switch sends many events
        }
    }

    /** Asks for a [check]; any thread. */
    fun request() { signal.trySend(Unit) }

    /** Something changed at [paths] (a directory, or the directory of a `gokt.yaml`): they are searched again. */
    fun search(paths: List<Path>) {
        synchronized(toSearch) { toSearch.addAll(paths) }
        request()
    }

    /** The user wants (or no longer wants) gokotlin set up in [dir], from the prompt or the action: the answer is kept, a yes also allows another try after a failure. */
    fun answer(dirs: Collection<Path>, yes: Boolean) {
        scope.launch(Dispatchers.IO) {
            checking.withLock {
                for (dir in dirs) {
                    val real = realPath(dir) ?: continue
                    GoktDirectoryChoices.getInstance()[real] = yes
                    candidates.getOrPut(dir) { directory(dir, real) }
                    asked.add(dir)
                    bindAsked.remove(dir)
                    told.remove(dir)
                }
                untrustedTold = false
            }
            request()
        }
    }

    private fun realPath(dir: Path): Path? = try { dir.toRealPath() } catch (_: IOException) { null }

    private fun directory(dir: Path, real: Path) = Directory(dir, real, GoktStandalonePlan.label(base!!, dir))

    /** What the modules of the project say, read once per [check]. */
    private class Model(val rules: GoktScanRules, val imported: Set<Path>, val importPending: Boolean, val owners: List<Pair<Path, String>>)

    private suspend fun model(base: Path): Model {
        val ours = GoktWorkspaceModules.existing(project)
        val excluded = HashSet<Path>()
        val imported = HashSet<Path>()
        val owners = ArrayList<Pair<Path, String>>()
        fun path(url: String): Path? = runCatching { Path.of(VfsUtilCore.urlToPath(url)) }.getOrNull()
        readAction {
            DirectoryIndexExcludePolicy.EP_NAME.getExtensions(project).forEach { p -> p.excludeUrlsForProject.mapNotNullTo(excluded, ::path) }
            val external = ModuleManager.getInstance(project).modules.filter { it.name !in ours }.mapNotNull { m -> ExternalSystemApiUtil.getExternalProjectPath(m)?.let { m.name to Path.of(it) } }.toMap()
            imported.addAll(external.values)
            for (module in WorkspaceModel.getInstance(project).currentSnapshot.entities(ModuleEntity::class.java)) {
                if (module.name in ours) continue
                for (content in module.contentRoots) {
                    content.excludedUrls.mapNotNullTo(excluded) { path(it.url.url) }
                    for (source in content.sourceRoots) {
                        val root = path(source.url.url) ?: continue
                        if ("resource" in source.rootTypeId.name) excluded.add(root) else if (module.name in external) owners.add(root to module.name)
                    }
                }
            }
        }
        // a Gradle project that was never imported (its first sync runs, or waits for the user): its directories may be modules soon
        val pending = imported.isEmpty() && listOf("settings.gradle.kts", "settings.gradle", "build.gradle.kts", "build.gradle").any { Files.isRegularFile(base.resolve(it)) }
        val files = FileTypeManager.getInstance()
        return Model(GoktScanRules(excluded, files::isFileIgnored), imported.mapNotNullTo(HashSet(), ::realPath), pending, owners.mapNotNull { (p, m) -> realPath(p)?.let { it to m } })
    }

    /** Brings modules, runs and the prompt to what the disk, the answers, the trust and the Gradle import say. */
    private suspend fun check() = checking.withLock {
        val base = base ?: return@withLock
        if (!first && candidates.isEmpty() && synchronized(toSearch) { toSearch.isEmpty() }) return@withLock
        withContext(Dispatchers.IO) {
            val choices = GoktDirectoryChoices.getInstance()
            val model = model(base)
            findCandidates(base, model, choices)
            val open = candidates.values.filter { it.real !in model.imported }
            val trusted = TrustedProjects.isProjectTrusted(project)
            val setUp = if (trusted) open.filter { choices[it.real] == true } else emptyList()
            active = setUp.associateBy { it.dir }
            runOff = if (model.importPending) emptySet() else open.map { it.dir }.filterTo(HashSet()) { it != base }
            watch(setUp.map { it.dir })
            val specs = specs(base, setUp, model)
            if (GoktWorkspaceModules.differs(project, specs)) {
                // the IDE may not have read a directory yet that no module has (`.genki/`): a root it does not know has no files
                specs.flatMap { it.roots }.forEach { LocalFileSystem.getInstance().refreshAndFindFileByNioFile(it.path) }
                withContext(Dispatchers.EDT) { GoktWorkspaceModules.apply(project, specs) }
            }
            first = false

            bindAsked.retainAll(active.keys)
            for (d in setUp) if (bindAsked.add(d.dir)) project.service<GoktAutoSync>().bind(d.dir)
            for (d in candidates.values) if (choices[d.real] == false && Files.isDirectory(d.work.root)) unlessBinding { GoktWorkDirectory.delete(d.work.root) }
            tell(open.filter { choices[it.real] == null }, open.filter { choices[it.real] == true }, trusted, model.importPending)
        }
    }

    /**
     * P-684: `go.mod` and `gokt.yaml` of a set up directory lie outside the content roots of its module. The VFS has to have read them and to watch their directory, or a `go get`
     * in a terminal goes unseen and no refresh follows.
     */
    private fun watch(dirs: List<Path>) {
        val lfs = LocalFileSystem.getInstance()
        for (dir in dirs) for (name in GoktAutoSyncPlan.triggerFiles) lfs.refreshAndFindFileByNioFile(dir.resolve(name))
        if (dirs.toSet() == watched) return
        watched = dirs.toSet()
        watches = lfs.replaceWatchedRoots(watches, emptyList(), dirs.map { it.toString() })
    }

    /** [candidates] from the paths to search, without the ones that are gone; a directory the user agreed to is one wherever it lies. */
    private suspend fun findCandidates(base: Path, model: Model, choices: GoktDirectoryChoices) {
        val context = currentCoroutineContext()
        val starts = synchronized(toSearch) { toSearch.toList().also { toSearch.clear() } }
        for (start in starts.take(MAX_STARTS)) {
            val result = GoktDirectoryScan.find(base, model.rules, start) { context.ensureActive() }
            if (!result.complete) LOG.info("the search for gokotlin directories in $start ended at a limit after ${result.entries} entries")
            for (dir in result.found) realPath(dir)?.let { real -> candidates.getOrPut(dir) { directory(dir, real) } }
        }
        if (first) {
            val realBase = realPath(base)
            if (realBase != null) for (real in choices.setUpBelow(realBase)) base.resolve(realBase.relativize(real)).normalize().let { dir -> candidates.getOrPut(dir) { directory(dir, real) } }
        }
        val gone = candidates.values.filter { d -> !GoktDirectoryScan.isGoktDirectory(d.dir) || (choices[d.real] != true && !GoktDirectoryScan.accepts(base, d.dir, model.rules)) }
        for (d in gone) {
            candidates.remove(d.dir)
            asked.remove(d.dir)
            told.remove(d.dir)
        }
        if (gone.any { !Files.isDirectory(it.real) }) {
            choices.prune()
            unlessBinding { GoktWorkDirectory.prune() }
        }
    }

    /** Work directories are deleted only while no `gokt bind` writes one; what stays goes at a later check or the next project open. */
    private inline fun unlessBinding(action: () -> Unit) {
        if (binding.tryLock()) try { action() } finally { binding.unlock() }
    }

    private fun specs(base: Path, setUp: List<Directory>, model: Model): List<GoktModuleSpec> {
        val ready = setUp.mapNotNull { d -> GoktStandalonePlan.sources(d.work.out)?.let { d to it } }
        val wished = HashMap<Path, String>()
        val used = HashSet<String>()
        ready.forEach { (d, _) ->
            val name = GoktStandalonePlan.moduleName(base, d.dir)
            wished[d.dir] = generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name-$it" }.first(used::add)
        }
        ownSources = ready.flatMap { (d, s) -> s.own.map { GoktStandalonePlan.seen(d.dir, d.real, it.path) to d.dir } }.toMap()
        val mains = ready.flatMap { (d, s) -> s.own.filter { !it.test }.map { it.path to wished.getValue(d.dir) } }.toMap()
        return ready.map { (d, s) ->
            GoktStandalonePlan.spec(wished.getValue(d.dir), d.dir, d.real, d.work.out, s, ownerModule = { lib -> model.owners.firstOrNull { lib.startsWith(it.first) }?.second }, ownerSpec = mains::get)
        }
    }

    // ---- questions and messages: at most one balloon a time for the question, one per problem

    private fun tell(unanswered: List<Directory>, agreed: List<Directory>, trusted: Boolean, importPending: Boolean) {
        val shown = prompt
        if (shown != null && (!trusted || unanswered.none { it.dir in shown.open })) {
            shown.notification.expire()
            prompt = null
        }
        if (!trusted) {
            if (!untrustedTold && (unanswered.isNotEmpty() || agreed.isNotEmpty())) {
                untrustedTold = true
                notify("gokotlin is not set up in ${names(unanswered + agreed)}", "It needs a trusted project: setting it up runs gokt and go. Trust the project, then the plugin goes on.", NotificationType.INFORMATION)
            }
            return
        }
        if (importPending || unanswered.none { it.dir !in asked }) return
        prompt?.notification?.expire()
        asked.addAll(unanswered.map { it.dir })
        val dirs = unanswered.map { it.dir }
        val notification = NotificationGroupManager.getInstance().getNotificationGroup("gokotlin setup").createNotification(
            "Set up gokotlin in ${GoktStandalonePlan.html(names(unanswered))}?",
            "No Gradle build covers ${if (dirs.size == 1) "it" else "them"}. For highlighting and navigation the plugin runs gokt bind there, which runs go and can download the modules of go.mod. " +
                "Nothing is written into the project.",
            NotificationType.INFORMATION,
        )
        if (dirs.size == 1) {
            notification.addAction(NotificationAction.createSimpleExpiring("Set Up") { answer(dirs, true) })
        } else {
            notification.addAction(NotificationAction.createSimpleExpiring("Set Up All ${dirs.size}") { answer(dirs, true) })
            for (d in unanswered) notification.addAction(NotificationAction.createSimple("Set Up") { answer(listOf(d.dir), true) }.apply {
                templatePresentation.setText("Set Up ${d.label}", false) // no mnemonic: a `_` in the name stays
            })
        }
        notification.addAction(NotificationAction.createSimpleExpiring("Don't Ask Again") {
            // the ones that were set up one by one from this balloon keep their yes
            answer(dirs.filter { dir -> realPath(dir)?.let { GoktDirectoryChoices.getInstance()[it] } == null }, false)
        })
        prompt = Prompt(notification, dirs.toSet())
        notification.notify(project)
    }

    private fun names(dirs: List<Directory>): String = dirs.take(3).joinToString(", ") { it.label } + if (dirs.size > 3) " and ${dirs.size - 3} more" else ""

    /** [title] and [text] are plain text. */
    private fun notify(title: String, text: String, type: NotificationType, vararg actions: NotificationAction) {
        val notification = NotificationGroupManager.getInstance().getNotificationGroup("gokotlin").createNotification(GoktStandalonePlan.html(title), GoktStandalonePlan.html(text), type)
        actions.forEach { notification.addAction(it) }
        notification.notify(project)
    }

    /** The same problem of a directory is said once, until the user asks for another try or a run succeeds. */
    private fun problem(d: Directory, text: String, show: () -> Unit = {
        notify("gokotlin: gokt bind failed in ${d.label}", text + if (d.work.isComplete) "\nThe analysis goes on with the files of the last run." else "", NotificationType.WARNING, NotificationAction.createSimpleExpiring("Try Again") { answer(listOf(d.dir), true) })
    }) {
        LOG.info("gokt bind for ${d.dir}: $text")
        if (told.put(d.dir, text) != text) show()
    }

    // ---- gokt bind

    /**
     * Runs `gokt bind --out` for each of [dirs] that is set up, one after another, then updates the modules. False when a sync of the project is in flight (the caller tries again);
     * else [onDone] runs on the EDT afterwards. Called by [GoktAutoSync], which owns the queue.
     */
    fun bind(dirs: List<Path>, onDone: () -> Unit): Boolean {
        if (!GoktSyncRunner.acquire(project)) return false
        scope.launch(Dispatchers.IO) {
            var ran = false
            for (dir in dirs) if (binding.withLock { run(active[dir] ?: return@withLock false) }) ran = true
            if (ran) check()
        }.invokeOnCompletion {
            GoktSyncRunner.release(project)
            ApplicationManager.getApplication().invokeLater { if (!project.isDisposed) onDone() }
        }
        return true
    }

    /** One `gokt bind --out`; true when it succeeded. The agreement and the trust are asked for again: the run may have waited. */
    private suspend fun run(d: Directory): Boolean {
        if (!TrustedProjects.isProjectTrusted(project) || GoktDirectoryChoices.getInstance()[d.real] != true) return false
        val settings = GoktSettings.getInstance()
        // no project directory: a gokt that lies in the project is not run
        val tools = GoktTools.resolve(settings.goktPath, settings.goPath, "", null, false, ToolContext.system())
        val gokt = tools.gokt
        if (gokt == null || !tools.ok) {
            problem(d, tools.message()) { GoktToolMissingException.notify(project, tools.message()) }
            return false
        }
        val enough = GoktSyncMemory.workersNow(
            project, d.dir.toString(), "gokotlin: gokt bind skipped",
            "The analysis of ${GoktStandalonePlan.html(d.label)} may be missing or out of date: close something, then right-click its gokt.yaml and choose Set Up gokotlin.",
        )
        if (enough == null) return false
        val output = try {
            d.work.create(d.real)
            val line = GoktLaunch.bindCommandLine(gokt, d.dir.toString(), d.work.out.toString(), tools.go)
            withBackgroundProgress(project, "gokotlin: gokt bind in ${d.label}", true) {
                coroutineToIndicator { indicator -> CapturingProcessHandler(line).runProcessWithProgressIndicator(indicator, TIMEOUT_MS) }
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive() // the project closes
            return false // the user stopped the run
        } catch (e: ExecutionException) {
            problem(d, "$gokt cannot be started: ${e.message}")
            return false
        } catch (e: IOException) {
            problem(d, "The work directory ${d.work.root} cannot be written: ${e.message}")
            return false
        }
        return finished(d, gokt, output)
    }

    private fun finished(d: Directory, gokt: String, output: ProcessOutput): Boolean {
        if (output.isCancelled) return false
        if (output.isTimeout) {
            problem(d, "gokt bind did not end in ${TIMEOUT_MS / 60_000} minutes and was stopped.")
            return false
        }
        if (output.exitCode != 0) {
            problem(d, GoktStandalonePlan.problem(output.exitCode, output.stderr, gokt))
            return false
        }
        if (output.stderr.isNotBlank()) LOG.info("gokt bind for ${d.dir}: ${output.stderr.trim()}")
        told.remove(d.dir)
        // the new files are in the VFS before the module names them, so they are indexed once
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(d.work.out)?.let { VfsUtil.markDirtyAndRefresh(false, true, true, it) }
        return true
    }

    companion object {
        private val LOG = logger<GoktStandalone>()

        /** One `gokt bind` at a time in the whole IDE: two windows can show the same directory, and each run takes up to about 1.2 GB. */
        private val binding = Mutex()

        /** Whether a Gradle import covers [dir]: a module of it has the directory as its project directory. */
        fun isImported(project: Project, dir: Path): Boolean = ModuleManager.getInstance(project).modules.any { m -> ExternalSystemApiUtil.getExternalProjectPath(m)?.let { Path.of(it) } == dir }

        const val QUIET_MS = 500L
        private const val TIMEOUT_MS = 15 * 60_000

        /** More new directories at once than this is a build or a checkout of something big: the rest is found when the project opens the next time. */
        private const val MAX_STARTS = 200
    }
}

/** Looks for gokotlin directories without Gradle when a project opens. */
class GoktStandaloneStartup : ProjectActivity {
    override suspend fun execute(project: Project) {
        if (inTests || !ApplicationManager.getApplication().isUnitTestMode) project.service<GoktStandalone>().start()
    }

    companion object {
        /** Off by default in tests: the service would remove the modules that a test makes itself. */
        @Volatile internal var inTests = false
    }
}
