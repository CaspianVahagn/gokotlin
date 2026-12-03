package gokotlin.goast

import java.io.File

/**
 * The environment of the tools that the compiler starts (`go`, `gofmt`, `gokt-bind`). A one-shot `gokt` passes `System.getenv()`; a warm compiler JVM that serves several
 * projects (the Gradle worker, P-49) passes the environment of each request instead: the variables of the worker process are those of whoever started it first.
 */
object ToolEnv {
    /** Replaces the whole environment of [pb] by [env] (when not null; null keeps what the process inherits) and resolves the program of [pb] on `PATH` of [env]. */
    fun apply(pb: ProcessBuilder, env: Map<String, String>?): ProcessBuilder {
        if (env == null) return pb
        val e = pb.environment()
        e.clear(); e.putAll(env)
        val cmd = pb.command()
        if (cmd.isNotEmpty()) cmd[0] = resolve(cmd[0], env)
        return pb
    }

    /** [program] as a path when it is a bare name found on `PATH` of [env]; otherwise unchanged (Java resolves a bare name on the PATH of the JVM itself, which may differ). */
    fun resolve(program: String, env: Map<String, String>): String {
        if (program.contains('/') || program.contains(File.separatorChar)) return program
        val path = env["PATH"].orEmpty().split(File.pathSeparator).filter { it.isNotBlank() }
        return path.map { File(it, program) }.firstOrNull { it.isFile && it.canExecute() }?.path ?: program
    }
}
