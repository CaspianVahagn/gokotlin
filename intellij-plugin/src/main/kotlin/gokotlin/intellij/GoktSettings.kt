package gokotlin.intellij

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.COLUMNS_LARGE
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.columns
import com.intellij.ui.dsl.builder.panel
import javax.swing.JLabel
import kotlin.reflect.KMutableProperty0

/**
 * Application settings (Settings | Tools | gokotlin): the `gokt`, `go` and `dlv` executables. Empty = detect ([GoktTools]): the setting, PATH, then the usual
 * install places (`~/.local/bin`, `~/go/bin`, `/usr/local/go/bin`, mise / asdf installs, a checkout's `cli/build/install/gokt/bin/gokt-jvm`).
 */
@Service(Service.Level.APP)
@State(name = "GoktSettings", storages = [Storage("gokotlin.xml")])
class GoktSettings : PersistentStateComponent<GoktSettings.State> {
    class State {
        var goktPath: String = ""
        var goPath: String = ""
        var dlvPath: String = ""
        /** S8-11: show the Go runtime, rt and library frames and stop in them while stepping (off: step filters and collapsed frames, ADR-0027) */
        var showLibraryFrames: Boolean = false
        /** P-101: run `goktSync` after a Gradle sync of a gokotlin project (stdlib, stubs, gen/) */
        var runSyncAfterImport: Boolean = true
        /** P-436: run `goktSync` (P-684: `gokt bind` without Gradle) and refresh the stubs when go.mod, gokt.yaml or the `import go.*` lines of a source file change */
        var runSyncOnChange: Boolean = true
    }

    private var state = State()
    override fun getState(): State = state
    override fun loadState(state: State) { this.state = state }

    var goktPath: String
        get() = state.goktPath
        set(value) { state.goktPath = value.trim() }

    var goPath: String
        get() = state.goPath
        set(value) { state.goPath = value.trim() }

    var dlvPath: String
        get() = state.dlvPath
        set(value) { state.dlvPath = value.trim() }

    var showLibraryFrames: Boolean
        get() = state.showLibraryFrames
        set(value) { state.showLibraryFrames = value }

    var runSyncAfterImport: Boolean
        get() = state.runSyncAfterImport
        set(value) { state.runSyncAfterImport = value }

    var runSyncOnChange: Boolean
        get() = state.runSyncOnChange
        set(value) { state.runSyncOnChange = value }

    companion object {
        fun getInstance(): GoktSettings = ApplicationManager.getApplication().getService(GoktSettings::class.java)
    }
}

class GoktSettingsConfigurable : BoundConfigurable("gokotlin") {
    override fun createPanel(): DialogPanel {
        val settings = GoktSettings.getInstance()
        return panel {
            toolRow("gokt executable:", GoktTools.GOKT, listOf("--version"), settings::goktPath,
                "Empty: detect (PATH, \$GOKT_INSTALL_DIR, ~/.local/bin, ~/go/bin, a checkout's cli/build/install/gokt/bin/gokt-jvm). gokt-jvm needs java (JAVA_HOME or PATH; the IDE's runtime is used if neither exists).") {
                GoktTools.findGokt("", null, ToolContext.system()).path
            }
            toolRow("go executable:", GoktTools.GO, listOf("version"), settings::goPath,
                "Empty: detect (PATH, \$GOROOT, /usr/local/go/bin, ~/sdk, mise, asdf). Its directory is put in front of PATH of gokt.") {
                GoktTools.findGo("", ToolContext.system()).path
            }
            toolRow("dlv executable:", GoktTools.DLV, listOf("version"), settings::dlvPath,
                "Empty: detect (PATH, \$GOBIN, \$(go env GOPATH)/bin, ~/go/bin, mise). Only Debug needs it.") {
                val ctx = ToolContext.system()
                GoktTools.findDlv("", GoktTools.findGo(settings.goPath, ctx).path, ctx).path
            }
            row {
                checkBox("Show library frames and step into them (Go runtime, rt, standard library)").bindSelected(settings::showLibraryFrames)
                    .comment("Off (default): the frames view lists the Kotlin frames only, and Step Into / Over / Out never stop in generated glue or library code (S8-11).")
            }
            row {
                checkBox("Run goktSync after Gradle sync").bindSelected(settings::runSyncAfterImport)
                    .comment("On (default): after each Gradle sync of a gokotlin project the gokotlin Gradle task goktSync runs in the background (stdlib, Go binding stubs, gen/), so a version bump or a changed `import go.*` needs no manual task (P-101).")
            }
            row {
                checkBox("Update the stubs when go.mod, gokt.yaml or go imports change").bindSelected(settings::runSyncOnChange)
                    .comment("On (default): saving a change of go.mod or gokt.yaml, or of the `import go.*` lines of a Kotlin file, updates the stubs in the background (debounced, one run at a time): goktSync in a Gradle project, gokt bind in a directory without Gradle. Completion for a new dependency needs no Gradle sync and no cache invalidation.")
            }
        }
    }

    /** A path field whose placeholder shows what detection found, and a Test button that runs the typed (else detected) tool, both off the EDT. */
    private fun com.intellij.ui.dsl.builder.Panel.toolRow(
        label: String, tool: String, versionArgs: List<String>, property: KMutableProperty0<String>, comment: String, detect: () -> String?,
    ) {
        val field = JBTextField()
        val result = JLabel(" ")
        row(label) {
            cell(field).columns(COLUMNS_LARGE).bindText(property).comment(comment)
            button("Test") {
                val typed = field.text.trim()
                result.text = "testing..."
                ApplicationManager.getApplication().executeOnPooledThread {
                    val text = test(tool, typed.ifEmpty { detect() }, versionArgs)
                    ApplicationManager.getApplication().invokeLater({ result.text = text }, ModalityState.any())
                }
            }
            cell(result)
        }
        field.emptyText.text = "detecting..."
        ApplicationManager.getApplication().executeOnPooledThread {
            val found = detect()
            val shown = found?.let { "$it  (${version(it, versionArgs).orEmpty()})" } ?: "not found"
            ApplicationManager.getApplication().invokeLater({ field.emptyText.text = shown }, ModalityState.any())
        }
    }

    private fun test(tool: String, path: String?, args: List<String>): String {
        if (path == null) return "$tool not found"
        return version(path, args)?.let { "OK: $it" } ?: "failed to run $path"
    }

    private fun version(path: String, args: List<String>): String? = try {
        val out = CapturingProcessHandler(GeneralCommandLine(path).withParameters(args)).runProcess(30_000)
        if (out.exitCode == 0) out.stdout.lineSequence().firstOrNull { it.isNotBlank() }?.trim() else null
    } catch (_: Exception) { null }
}
