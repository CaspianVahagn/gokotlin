package gokotlin.intellij

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.PathEnvironmentVariableUtil
import com.intellij.util.execution.ParametersListUtil
import java.io.File

/** The `gokt` command lines of the run configuration (S8-09). */
object GoktLaunch {
    /** What `gokt debug` prints when Delve listens (Delve's own line, passed through). */
    val LISTENING = Regex("""API server listening at: (\S+)""")

    /**
     * `gokt run [-- args]` or `gokt debug --listen 127.0.0.1:0 [-- args]` in [projectDir]. Debug without `--break`: the breakpoints are set over the Delve session,
     * and the program stays stopped at its entry until the debug process continues it.
     */
    fun commandLine(gokt: String, projectDir: String, debug: Boolean, programArguments: String, go: String? = null, dlv: String? = null, parentPath: String? = null): GeneralCommandLine {
        val line = GeneralCommandLine(gokt).withWorkDirectory(projectDir).withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
        if (debug) line.addParameters("debug", "--listen", "127.0.0.1:0") else line.addParameter("run")
        val args = ParametersListUtil.parse(programArguments)
        if (args.isNotEmpty()) { line.addParameter("--"); line.addParameters(args) }
        return withTools(line, gokt, go, dlv, parentPath)
    }

    /** P-683: `gokt bind --out <out>` in [projectDir]: a list of arguments, no shell. */
    fun bindCommandLine(gokt: String, projectDir: String, out: String, go: String?, parentPath: String? = null): GeneralCommandLine {
        val line = GeneralCommandLine(gokt).withWorkDirectory(projectDir).withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
        line.addParameters("bind", "--out", out)
        return withTools(line, gokt, go, null, parentPath)
    }

    private fun withTools(line: GeneralCommandLine, gokt: String, go: String?, dlv: String?, parentPath: String?): GeneralCommandLine {
        // gokt finds go and dlv on PATH only: the directories of the ones the plugin found go in front of it
        val front = listOfNotNull(go, dlv).mapNotNull { File(it).absoluteFile.parent }.distinct()
        if (front.isNotEmpty()) {
            val rest = parentPath ?: line.parentEnvironment["PATH"].orEmpty()
            line.withEnvironment("PATH", (front + listOfNotNull(rest.takeIf { it.isNotEmpty() })).joinToString(File.pathSeparator))
        }
        // only the JVM launcher needs a JDK: the native gokt finds or downloads its own. Without JAVA_HOME and a java on PATH use the runtime this process runs on
        if (File(gokt).name.removeSuffix(".bat") == "gokt-jvm" && System.getenv("JAVA_HOME").isNullOrEmpty() && PathEnvironmentVariableUtil.findInPath("java") == null)
            line.withEnvironment("JAVA_HOME", System.getProperty("java.home"))
        return line
    }
}
