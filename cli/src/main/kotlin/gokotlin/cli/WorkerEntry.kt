package gokotlin.cli

import java.nio.file.Path

/**
 * One request of a warm compiler process (P-49; since P-254 the daemon of `gokt serve`, [ServeMain]): one compile request after another in the same JVM.
 *
 * What makes a long-lived process safe (Q27):
 * - requests run one at a time ([lock]): the Kotlin frontend (`FrontendBridge`) is one-at-a-time anyway, and the output of two builds must not interleave;
 * - every request carries its working directory and its environment: nothing is read from the environment or the working directory of the worker process (`GOKT_BIND`,
 *   `GOKT_BIND_TRANSITIVE`, `GOFLAGS`, `PATH`, ... are the ones of the build that asked), and the Go tools it starts get exactly that environment;
 * - nothing else is kept between requests: every build creates its own session, bindings and layout; only the IntelliJ application environment of the Kotlin compiler is
 *   process-wide (created once, never disposed), as in the golden runner that compiles hundreds of cases in one JVM.
 */
object WorkerEntry {
    private val lock = Any()
    private var served = 0

    /**
     * Runs `gokt <args>` in [cwd] with [env] and returns its exit code (0 ok, 1 project or compile error, 2 usage or internal error); messages go to stdout / stderr of this process.
     * P-252a: `["compile-request", "<request.json>"]` runs a compile request of the native `gokt` ([CompileMain]; a relative path is below [cwd]) instead of a command line.
     */
    @JvmStatic
    fun run(args: List<String>, cwd: String, env: Map<String, String>): Int = synchronized(lock) {
        served++
        // a thread of its own with the stack of a main thread: the Kotlin frontend recurses deeply, a Gradle worker thread has the small default
        var code = 2
        var failure: Throwable? = null
        val thread = Thread(null, {
            try {
                code = if (args.firstOrNull() == CompileMain.WORKER_KIND && args.size == 2) CompileMain.run(Path.of(cwd).resolve(args[1]), System.err, env)
                else Cli.execute(args, Path.of(cwd), System.out, System.err, null, env)
            } catch (t: Throwable) { failure = t }
        }, "gokt-worker-request", 64L shl 20)
        thread.start()
        thread.join()
        failure?.let { throw it }
        AotCache.afterCommand(if (args.firstOrNull() == CompileMain.WORKER_KIND) listOf("build") else args, env) // P-250: once per process, after its first compiling request
        code
    }

    /** How many requests this JVM has served. */
    @JvmStatic
    fun served(): Int = synchronized(lock) { served }

    /** The process id of this JVM. */
    @JvmStatic
    fun pid(): Long = ProcessHandle.current().pid()
}
