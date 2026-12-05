package gokotlin.intellij

import com.intellij.execution.Executor
import com.intellij.execution.configurations.CommandLineState
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.ConfigurationTypeBase
import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationBase
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.process.KillableColoredProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessTerminatedListener
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.icons.AllIcons
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import java.nio.file.Path
import javax.swing.JComponent

class GoktRunOptions : RunConfigurationOptions() {
    var projectDir by string("")
    var programArguments by string("")
}

class GoktConfigurationType : ConfigurationTypeBase("GoktRunConfiguration", "gokotlin", "Run a gokotlin program with gokt run / gokt debug", AllIcons.RunConfigurations.Application) {
    val factory: ConfigurationFactory = object : ConfigurationFactory(this) {
        override fun getId(): String = "gokotlin"
        override fun createTemplateConfiguration(project: Project): RunConfiguration = GoktRunConfiguration(project, this, "gokotlin")
        override fun getOptionsClass(): Class<out RunConfigurationOptions> = GoktRunOptions::class.java
    }

    init { addFactory(factory) }

    companion object {
        fun getInstance(): GoktConfigurationType = ConfigurationTypeUtil.findConfigurationType(GoktConfigurationType::class.java)
    }
}

/** `gokt run` / `gokt debug` of the gokotlin project in [projectDir] (the directory with `go.mod`). */
class GoktRunConfiguration(project: Project, factory: ConfigurationFactory, name: String) : RunConfigurationBase<GoktRunOptions>(project, factory, name) {
    public override fun getOptions(): GoktRunOptions = super.getOptions() as GoktRunOptions

    var projectDir: String
        get() = options.projectDir ?: ""
        set(value) { options.projectDir = value }
    var programArguments: String
        get() = options.programArguments ?: ""
        set(value) { options.programArguments = value }

    override fun getConfigurationEditor(): SettingsEditor<GoktRunConfiguration> = GoktSettingsEditor(project)

    override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState = GoktRunState(this, environment, executor.id == "Debug")
}

class GoktRunState(private val config: GoktRunConfiguration, environment: ExecutionEnvironment, val debug: Boolean) : CommandLineState(environment) {
    override fun startProcess(): ProcessHandler {
        val settings = GoktSettings.getInstance()
        val tools = GoktTools.resolve(settings.goktPath, settings.goPath, settings.dlvPath, config.projectDir.takeIf { it.isNotEmpty() }?.let { Path.of(it) }, debug, ToolContext.system())
        if (!tools.ok) throw GoktToolMissingException(tools.message())
        val line = GoktLaunch.commandLine(tools.gokt.orEmpty(), config.projectDir, debug, config.programArguments, tools.go, tools.dlv)
        val handler = KillableColoredProcessHandler(line)
        ProcessTerminatedListener.attach(handler)
        return handler
    }
}

private class GoktSettingsEditor(private val project: Project) : SettingsEditor<GoktRunConfiguration>() {
    private val dir = TextFieldWithBrowseButton().also {
        it.addBrowseFolderListener(project, com.intellij.openapi.fileChooser.FileChooserDescriptorFactory.createSingleFolderDescriptor().withTitle("gokotlin Project Directory"))
    }
    private val args = JBTextField()

    override fun resetEditorFrom(s: GoktRunConfiguration) { dir.text = s.projectDir; args.text = s.programArguments }
    override fun applyEditorTo(s: GoktRunConfiguration) { s.projectDir = dir.text.trim(); s.programArguments = args.text.trim() }
    override fun createEditor(): JComponent = FormBuilder.createFormBuilder()
        .addLabeledComponent("Project directory (go.mod):", dir)
        .addLabeledComponent("Program arguments:", args)
        .panel
}
