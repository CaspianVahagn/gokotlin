package gokotlin.intellij

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.PathEnvironmentVariableUtil
import com.intellij.util.execution.ParametersListUtil

/** The `gokt` command lines of the run configuration (S8-09). */
object GoktLaunch {
    /** What `gokt debug` prints when Delve listens (Delve's own line, passed through). */
    val LISTENING = Regex("""API server listening at: (\S+)""")

    /**
     * `gokt run [-- args]` or `gokt debug --listen 127.0.0.1:0 [-- args]` in [projectDir]. Debug without `--break`: the breakpoints are set over the Delve session,
     * and the program stays stopped at its entry until the debug process continues it.
     */
    fun commandLine(gokt: String, projectDir: String, debug: Boolean, programArguments: String): GeneralCommandLine {
        val line = GeneralCommandLine(gokt).withWorkDirectory(projectDir).withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
        if (debug) line.addParameters("debug", "--listen", "127.0.0.1:0") else line.addParameter("run")
        val args = ParametersListUtil.parse(programArguments)
        if (args.isNotEmpty()) { line.addParameter("--"); line.addParameters(args) }
        // gokt is a JVM program: without JAVA_HOME and a java on PATH use the runtime this process runs on
        if (System.getenv("JAVA_HOME").isNullOrEmpty() && PathEnvironmentVariableUtil.findInPath("java") == null) line.withEnvironment("JAVA_HOME", System.getProperty("java.home"))
        return line
    }
}
