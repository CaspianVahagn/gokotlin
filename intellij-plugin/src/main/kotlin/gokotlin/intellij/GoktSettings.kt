package gokotlin.intellij

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.columns
import com.intellij.ui.dsl.builder.COLUMNS_LARGE
import com.intellij.ui.dsl.builder.panel
import java.nio.file.Files
import java.nio.file.Path

/** Application setting: the `gokt` launcher (Settings | Tools | gokotlin). Empty = look for `cli/build/install/gokt/bin/gokt` above the project, then `gokt` on PATH. */
@Service(Service.Level.APP)
@State(name = "GoktSettings", storages = [Storage("gokotlin.xml")])
class GoktSettings : PersistentStateComponent<GoktSettings.State> {
    class State {
        var goktPath: String = ""
        /** S8-11: show the Go runtime, rt and library frames and stop in them while stepping (off: step filters and collapsed frames, ADR-0027) */
        var showLibraryFrames: Boolean = false
    }

    private var state = State()
    override fun getState(): State = state
    override fun loadState(state: State) { this.state = state }

    var goktPath: String
        get() = state.goktPath
        set(value) { state.goktPath = value.trim() }

    var showLibraryFrames: Boolean
        get() = state.showLibraryFrames
        set(value) { state.showLibraryFrames = value }

    companion object {
        fun getInstance(): GoktSettings = ApplicationManager.getApplication().getService(GoktSettings::class.java)

        /** The command to run: the setting, else a checkout's `cli/build/install/gokt/bin/gokt` above [projectDir], else `gokt` (PATH). */
        fun resolveGokt(configured: String, projectDir: Path?): String {
            if (configured.isNotBlank()) return configured
            var dir = projectDir
            while (dir != null) {
                val candidate = dir.resolve("cli/build/install/gokt/bin/gokt-jvm")
                if (Files.isExecutable(candidate)) return candidate.toString()
                dir = dir.parent
            }
            return "gokt"
        }
    }
}

class GoktSettingsConfigurable : BoundConfigurable("gokotlin") {
    override fun createPanel(): DialogPanel {
        val settings = GoktSettings.getInstance()
        return panel {
            row("gokt executable:") {
                textField().columns(COLUMNS_LARGE).bindText(settings::goktPath)
                    .comment("Empty: cli/build/install/gokt/bin/gokt of the checkout above the project, else gokt on PATH. gokt needs java (JAVA_HOME or PATH; the IDE's runtime is used if neither exists), go and dlv on PATH.")
            }
            row {
                checkBox("Show library frames and step into them (Go runtime, rt, standard library)").bindSelected(settings::showLibraryFrames)
                    .comment("Off (default): the frames view lists the Kotlin frames only, and Step Into / Over / Out never stop in generated glue or library code (S8-11).")
            }
        }
    }
}
